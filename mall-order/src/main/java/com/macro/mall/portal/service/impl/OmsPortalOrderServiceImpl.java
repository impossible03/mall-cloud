package com.macro.mall.portal.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import com.github.pagehelper.PageHelper;
import com.macro.mall.common.api.CommonPage;
import com.macro.mall.common.exception.Asserts;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.mapper.*;
import com.macro.mall.model.*;
import com.macro.mall.infrastructure.mq.CancelOrderSender;
import com.macro.mall.infrastructure.persistence.mybatis.PortalOrderDao;
import com.macro.mall.infrastructure.persistence.mybatis.PortalOrderItemDao;
import com.macro.mall.portal.domain.*;
import com.macro.mall.portal.service.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
// ★ 已移除 Spring Security 的 SecurityContext/SecurityContextHolder（鉴权上移网关，用户信息走 X-User-Name 头）
import com.macro.mall.common.util.UserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 前台订单管理Service
 * Created by macro on 2018/8/30.
 */
@Slf4j
@Service
public class OmsPortalOrderServiceImpl implements OmsPortalOrderService {

    private static final String UNLOCK_SCRIPT = "if redis.call('get', KEYS[1]) == ARGV[1] " +
            "then return redis.call('del', KEYS[1]) " +
            "else return 0 end";

    // 预扣：原子判断 + 扣减（防超卖核心）
    private static final String DEDUCT_STOCK_SCRIPT = "local stock = tonumber(redis.call('get', KEYS[1])) " +
            "if stock == nil or stock < tonumber(ARGV[1]) then return 0 end " +
            "redis.call('decrby', KEYS[1], ARGV[1]) " +
            "return 1";

    // 回补：下单失败 / 取消订单时加回。
    // ⚠️ 必须先判断 key 是否存在 —— INCRBY 作用在**不存在的 key** 上会创建一个值为 ARGV[1] 的
    // **永久 key**（TTL=-1）；而 deductRedisStock 的懒加载判定是 `if (get(key) == null)`，
    // 永久 key 会被当成"有效缓存"，于是这个凭空造出来的错误值**再也不会被 DB 刷新** →
    // 持续性的「超卖」或「误判库存不足」。
    // key 不存在时的正确语义是「什么都不做」：下次下单懒加载会以 DB 为准重建，自动纠正。
    private static final String REVERT_STOCK_SCRIPT = "if redis.call('exists', KEYS[1]) == 1 then "
            + "return redis.call('incrby', KEYS[1], ARGV[1]) end "
            + "return 0";

    // 库存 key
    private static final String STOCK_KEY_PREFIX = "pms:stock:";

    private final ThreadPoolTaskExecutor orderConfirmExecutor;

    private final UmsMemberService memberService;
    private final OmsCartItemService cartItemService;
    private final UmsMemberReceiveAddressService memberReceiveAddressService;
    private final UmsMemberCouponService memberCouponService;
    private final UmsIntegrationConsumeSettingMapper integrationConsumeSettingMapper;
    private final PmsSkuStockMapper skuStockMapper;
    private final OmsOrderMapper orderMapper;
    private final PortalOrderItemDao orderItemDao;
    private final SmsCouponHistoryMapper couponHistoryMapper;
    private final RedisService redisService;
    @Value("${redis.key.orderId}")
    private String REDIS_KEY_ORDER_ID;
    @Value("${redis.database}")
    private String REDIS_DATABASE;
    private final PortalOrderDao portalOrderDao;
    private final OmsOrderSettingMapper orderSettingMapper;
    private final OmsOrderItemMapper orderItemMapper;
    private final CancelOrderSender cancelOrderSender;

    public OmsPortalOrderServiceImpl(
            @Qualifier("orderConfirmExecutor") ThreadPoolTaskExecutor orderConfirmExecutor,
            UmsMemberService memberService,
            OmsCartItemService cartItemService,
            UmsMemberReceiveAddressService memberReceiveAddressService,
            UmsMemberCouponService memberCouponService,
            UmsIntegrationConsumeSettingMapper integrationConsumeSettingMapper,
            PmsSkuStockMapper skuStockMapper,
            OmsOrderMapper orderMapper,
            PortalOrderItemDao orderItemDao,
            SmsCouponHistoryMapper couponHistoryMapper,
            RedisService redisService,
            PortalOrderDao portalOrderDao,
            OmsOrderSettingMapper orderSettingMapper,
            OmsOrderItemMapper orderItemMapper,
            CancelOrderSender cancelOrderSender) {
        this.orderConfirmExecutor = orderConfirmExecutor;
        this.memberService = memberService;
        this.cartItemService = cartItemService;
        this.memberReceiveAddressService = memberReceiveAddressService;
        this.memberCouponService = memberCouponService;
        this.integrationConsumeSettingMapper = integrationConsumeSettingMapper;
        this.skuStockMapper = skuStockMapper;
        this.orderMapper = orderMapper;
        this.orderItemDao = orderItemDao;
        this.couponHistoryMapper = couponHistoryMapper;
        this.redisService = redisService;
        this.portalOrderDao = portalOrderDao;
        this.orderSettingMapper = orderSettingMapper;
        this.orderItemMapper = orderItemMapper;
        this.cancelOrderSender = cancelOrderSender;
    }

    /**
     * 下单确认
     * 
     * @param cartIds 购物车id列表
     * @return 订单确认结果
     */
    @Override
    public ConfirmOrderResult generateConfirmOrder(List<Long> cartIds) {
        ConfirmOrderResult result = new ConfirmOrderResult();

        // ① 主线程同步拿用户（UserContext 的 ThreadLocal 异步线程拿不到）
        UmsMember currentMember = memberService.getCurrentMember();
        // ② 抓取主线程的"用户名"，异步任务里显式传递（等价于原来手动传 SecurityContext 的做法）
        String currentUsername = currentMember.getUsername();
        Long memberId = currentMember.getId();

        // ③ 三个互不依赖的查询并行发起
        // 获取购物车信息
        CompletableFuture<List<CartPromotionItem>> cartFuture = CompletableFuture.supplyAsync(
                () -> cartItemService.listPromotion(memberId, cartIds),
                orderConfirmExecutor);
        // 获取用户收货地址列表
        CompletableFuture<List<UmsMemberReceiveAddress>> addressFuture = CompletableFuture.supplyAsync(
                () -> {
                    UserContext.setUserName(currentUsername); // 显式传递用户（异步线程没有请求上下文）
                    try {
                        return memberReceiveAddressService.list();
                    } finally {
                        UserContext.clear(); // ⚠️ 线程池复用会串号，必须清理
                    }
                },
                orderConfirmExecutor);
        // 获取积分使用规则
        CompletableFuture<UmsIntegrationConsumeSetting> settingFuture = CompletableFuture.supplyAsync(
                () -> integrationConsumeSettingMapper.selectByPrimaryKey(1L),
                orderConfirmExecutor);

        // ④ 依赖购物车结果的链式任务
        CompletableFuture<List<SmsCouponHistoryDetail>> couponFuture = cartFuture.thenCompose(
                carts -> CompletableFuture.supplyAsync(
                        () -> {
                            UserContext.setUserName(currentUsername); // 显式传递用户（异步线程没有请求上下文）
                            try {
                                return memberCouponService.listCart(carts, 1);
                            } finally {
                                UserContext.clear(); // ⚠️ 线程池复用会串号，必须清理
                            }
                        },
                        orderConfirmExecutor));

        // ========== 核心数据：必须成功，失败即整体失败 ==========
        List<CartPromotionItem> cartList;
        try {
            cartList = cartFuture.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("获取购物车信息失败", e);
            Asserts.fail("获取购物车信息失败，请重试");
            return null; // 这里实际上 Asserts.fail 会抛异常，return 不会走到
        }

        result.setCartPromotionItemList(cartList);
        result.setCalcAmount(calcCartAmount(cartList)); // 纯计算，购物车到手即算

        // ========== 非核心数据：各自降级兜底，不影响页面主流程 ==========
        result.setMemberReceiveAddressList(getWithFallback(addressFuture,
                Collections.emptyList(), "收货地址"));
        result.setCouponHistoryDetailList(getWithFallback(couponFuture,
                Collections.emptyList(), "可用优惠券"));
        result.setIntegrationConsumeSetting(getWithFallback(settingFuture,
                null, "积分使用规则"));

        // 主线程已有用户，无需 future
        result.setMemberIntegration(currentMember.getIntegration());

        // 生成下单幂等令牌，返回给前端；提交订单时前端需回传此 token（防重复提交）
        result.setOrderToken(UUID.randomUUID().toString().replace("-", ""));

        return result;
    }

    /**
     * 带超时的降级取值：查询成功返回结果，失败/超时返回兜底值
     */
    private <T> T getWithFallback(CompletableFuture<T> future, T fallback, String bizName) {
        try {
            return future.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("获取{}失败，使用降级数据", bizName, e);
            return fallback;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateOrder(OrderParam orderParam) {
        UmsMember member = memberService.getCurrentMember();
        // 获取锁
        String idempotentKey = acquireOrderToken(orderParam, member);

        List<CartPromotionItem> deductedCarts = new ArrayList<>(); // ⭐ 记录已预扣的商品

        // ⭐ 补偿钩子必须在**产生第一个副作用之前**注册，且「要不要回补」只认事务的最终结果
        // （afterCompletion 的 status），不认「有没有抛异常」—— 详见 registerRollbackCompensation。
        boolean syncActive = TransactionSynchronizationManager.isSynchronizationActive();
        if (syncActive) {
            registerRollbackCompensation(idempotentKey, member.getId(), deductedCarts);
        }

        try {
            // ① 加载 + 幂等
            validateAddress(orderParam);
            List<CartPromotionItem> carts = cartItemService.listPromotion(member.getId(), orderParam.getCartIds());

            // ② 校验购物车商品非空（防止空 items 导致明细 SQL 拼接失败）
            if (CollUtil.isEmpty(carts)) {
                Asserts.fail("请先选择要购买的商品");
            }

            // ③ 组装订单明细
            List<OmsOrderItem> items = buildOrderItemList(carts);

            // ③ Redis 预扣库存（第一道：挡在 DB 前，大量必失败请求在此被拦，减轻 DB 压力）
            for (CartPromotionItem c : carts) {
                deductRedisStock(c.getProductSkuId(), c.getQuantity());
                deductedCarts.add(c); // ⭐ 预扣成功才记录，避免回补没预扣的
            }

            // ⑤ 营销计算（优惠券 → 积分 → 实付，顺序不能变）
            handleCoupon(items, carts, orderParam);
            handleIntegration(items, orderParam, member);
            handleRealAmount(items);

            // ⑤ 锁定库存（DB 乐观锁兜底，防超卖第二层）
            lockStock(carts);

            // ⑥ 组装订单对象
            OmsOrder order = buildOrder(items, orderParam, member);

            // ⑦ 持久化 + 副作用（全部在事务内）
            saveOrder(order, items, orderParam, member);
            deleteCartItemList(carts, member); // 下单成功后删除对应购物车商品

            // 标记 token + 事务提交后再发延迟消息（MQ 不可用不阻塞下单）
            markOrderTokenUsed(idempotentKey, order.getId());

            return buildResult(order, items);
        } catch (Exception e) {
            // 只在「没有事务同步器」时兜底（理论上走不到：接口与实现类都标了 @Transactional，
            // 且都是经 Spring 代理调用的公开方法）。有同步器时回补一律交给 afterCompletion，
            // **绝不能在这里也补一次** —— 两处都补 = 双倍回补 → Redis 库存虚高 → 超卖。
            if (!syncActive) {
                compensateRollback(idempotentKey, member.getId(), deductedCarts);
            }
            throw e;
        }

    }

    private String acquireOrderToken(OrderParam orderParam, UmsMember member) {
        // 幂等校验：同一 token 只能成功下单一次（setnx 抢锁）
        if (StringUtils.isEmpty(orderParam.getOrderToken())) {
            Asserts.fail("缺少下单令牌，请刷新页面重试");
        }

        String idempotentKey = "portal:order:token:" + orderParam.getOrderToken();

        Boolean acquired = redisService.setIfAbsent(idempotentKey, member.getId(), 60);
        if (!Boolean.TRUE.equals(acquired)) {
            Asserts.fail("订单处理中，请勿重复提交");
        }

        // 校验 + setnx 抢锁，失败直接 fail
        return idempotentKey;
    }

    private void markOrderTokenUsed(String token, Long orderId) {
        // ✅ 注册事务回调：**提交成功**才标记 token + 发延迟消息（替代原 set USED）。
        // ⚠️ 回滚时释放 token 不在这里做 —— 由 generateOrder 开头注册的
        //    registerRollbackCompensation 统一负责（同一件事只留一个执行者）。
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // 一次性幂等 token：标记已用，TTL 覆盖用户重复提交的合理窗口（1天），防止重复下单
                redisService.set(token, "USED", 86400);
                // 事务已提交，订单已落库，此时发延迟消息失败不影响下单成功
                sendDelayMessageCancelOrder(orderId);
            }
        });
    }

    /**
     * 注册「事务回滚后回补 Redis 预扣库存」的钩子。
     *
     * <h3>为什么不用 try/catch 就地回补</h3>
     * catch 里补偿的隐含假设是「抛了异常 = 事务一定会回滚」，这个假设有三个破洞：
     * <ol>
     * <li><b>提交阶段失败进不了 catch</b>：方法体全部执行完、正常 return 之后，事务才在 commit 时
     * 失败（提交时连接断开 / 资源提交失败 / 内层方法标了 rollback-only 而外层仍尝试提交，
     * 抛 UnexpectedRollbackException…）。此时 DB 回滚了，Redis 却永远不会回补 →
     * 库存永久偏低（少卖），直到 key 过期才自愈。</li>
     * <li><b>catch (Exception) 漏掉 Error</b>：OOM / StackOverflowError 同样会让事务回滚，
     * 但 catch 拦不到。</li>
     * <li><b>看不到外层事务的最终结果</b>：本方法是 REQUIRED，若将来被外层事务方法调用，
     * 真正的回滚点在外层，内层 catch 只能看到「自己这段抛没抛异常」。</li>
     * </ol>
     * 而 {@code afterCompletion(status)} 拿到的是**事务已经落定的事实**：回滚完成、DB 行锁已释放、
     * 连接已归还。此时再回补 Redis，才是「以 DB 为准纠正缓存」，而不是「用猜测纠正缓存」。
     *
     * <p>⚠️ 还有一层时序收益：catch 执行时事务尚未结束，DB 行锁还捏在手里，而 Redis 已经加回去了 ——
     * 并发请求会看到「有货」并预扣成功，然后卡在 {@code lockStockBySkuId} 的行锁上，
     * 等于把用户请求挂到数据库锁上。afterCompletion 之后回补没有这个问题。
     */
    private void registerRollbackCompensation(String idempotentKey, Long memberId,
            List<CartPromotionItem> deductedCarts) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                // 用 != COMMITTED 而不是 == ROLLED_BACK：UNKNOWN（多资源部分提交）按回滚处理——
                // 宁可少卖（TTL 到期后懒加载会以 DB 重建），也不要多卖。
                if (status != STATUS_COMMITTED) {
                    compensateRollback(idempotentKey, memberId, deductedCarts);
                }
            }
        });
    }

    /**
     * 事务确认回滚后的补偿：回补 Redis 预扣库存 + 释放下单令牌。
     *
     * <p>只在「事务结果已确定是回滚」之后调用（afterCompletion），
     * 或没有事务同步器时的降级路径。
     */
    private void compensateRollback(String idempotentKey, Long memberId,
            List<CartPromotionItem> deductedCarts) {
        // ⚠️ 顺序不能反：先恢复可售库存，再放开幂等令牌。
        // 反过来的话会出现「令牌已释放 → 用户能重试，但 Redis 还是扣减后的值」的窗口，
        // 重试请求会误报「库存不足，已被抢光」。
        for (CartPromotionItem c : deductedCarts) {
            try {
                revertRedisStock(c.getProductSkuId(), c.getQuantity());
            } catch (Exception e) {
                // afterCompletion 里抛出的异常会被 Spring 吞掉（只打日志、不会传回调用方），
                // 所以这里必须自己兜住：否则回补失败是静默的，库存会一直偏低直到 key 过期。
                log.error("事务回滚后回补 Redis 库存失败，skuId={}, quantity={}，"
                        + "该 SKU 库存将偏低直至 key 过期", c.getProductSkuId(), c.getQuantity(), e);
            }
        }
        releaseOrderToken(idempotentKey, memberId);
    }

    private void releaseOrderToken(String token, Long memberId) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(UNLOCK_SCRIPT, Long.class);
        // 返回 1：删除成功（锁是自己的）；返回 0：锁已过期被换主，不用处理
        redisService.execute(script, Collections.singletonList(token), memberId);
    }

    private void validateAddress(OrderParam orderParam) {
        // 校验收货地址
        if (orderParam.getMemberReceiveAddressId() == null) {
            Asserts.fail("请选择收货地址！");
        }
    }

    private List<OmsOrderItem> buildOrderItemList(List<CartPromotionItem> cartPromotionItemList) {
        return cartPromotionItemList.stream()
                .map(this::toOrderItem)
                .collect(Collectors.toList());
    }

    private OmsOrderItem toOrderItem(CartPromotionItem c) {
        return OmsOrderItem.builder()
                .productId(c.getProductId())
                .productName(c.getProductName())
                .productPic(c.getProductPic())
                .productAttr(c.getProductAttr())
                .productBrand(c.getProductBrand())
                .productSn(c.getProductSn())
                .productPrice(c.getPrice())
                .productQuantity(c.getQuantity())
                .productSkuId(c.getProductSkuId())
                .productSkuCode(c.getProductSkuCode())
                .productCategoryId(c.getProductCategoryId())
                .promotionAmount(c.getReduceAmount())
                .promotionName(c.getPromotionMessage())
                .giftIntegration(c.getIntegration())
                .giftGrowth(c.getGrowth())
                .build();
    }

    private void deductRedisStock(Long skuId, Integer quantity) {
        String key = STOCK_KEY_PREFIX + skuId;
        // 懒加载：先查 Redis，key 存在则直接用；不存在才从 DB 读可售库存写入，
        // 避免 setIfAbsent 参数总是先求值导致"每个请求都查一次 DB"（缓存击穿隐患）
        if (redisService.get(key) == null) {
            redisService.set(key, getAvailableStock(skuId), 3600);
        }

        DefaultRedisScript<Long> script = new DefaultRedisScript<>(DEDUCT_STOCK_SCRIPT, Long.class);
        Long result = redisService.execute(script, Collections.singletonList(key), quantity);
        if (result == null || result == 0L) {
            Asserts.fail("库存不足，已被抢光");
        }
    }

    private int getAvailableStock(Long skuId) {
        PmsSkuStock skuStock = skuStockMapper.selectByPrimaryKey(skuId);
        return skuStock.getStock() - skuStock.getLockStock(); // 可售 = 总库存 - 已锁定
    }

    @Override
    public void preloadStock(List<Long> skuIds) {
        if (CollUtil.isEmpty(skuIds)) {
            Asserts.fail("请提供要预热的 skuId 列表");
        }
        // 统一写入 key / 值 / TTL，与 deductRedisStock 懒加载初始化的口径完全一致
        for (Long skuId : skuIds) {
            redisService.set(STOCK_KEY_PREFIX + skuId, getAvailableStock(skuId), 3600);
        }
    }

    private void handleCoupon(List<OmsOrderItem> orderItemList, List<CartPromotionItem> carts, OrderParam orderParam) {
        if (orderParam.getCouponId() == null) {
            // 不用优惠券
            for (OmsOrderItem orderItem : orderItemList) {
                orderItem.setCouponAmount(new BigDecimal(0));
            }
        } else {
            // 使用优惠券
            SmsCouponHistoryDetail couponHistoryDetail = getUseCoupon(carts, orderParam.getCouponId());
            if (couponHistoryDetail == null) {
                Asserts.fail("该优惠券不可用");
            }
            handleCouponAmount(orderItemList, couponHistoryDetail);
        }
    }

    private void handleIntegration(List<OmsOrderItem> orderItemList, OrderParam orderParam, UmsMember member) {
        if (orderParam.getUseIntegration() == null || orderParam.getUseIntegration().equals(0)) {
            for (OmsOrderItem orderItem : orderItemList) {
                orderItem.setIntegrationAmount(new BigDecimal(0));
            }
        } else {
            BigDecimal totalAmount = calcTotalAmount(orderItemList);
            BigDecimal integrationAmount = getUseIntegrationAmount(
                    orderParam.getUseIntegration(), totalAmount, member, orderParam.getCouponId() != null);
            if (integrationAmount.compareTo(new BigDecimal(0)) == 0) {
                Asserts.fail("积分不可用");
            } else {
                for (OmsOrderItem orderItem : orderItemList) {
                    BigDecimal perAmount = orderItem.getProductPrice()
                            .divide(totalAmount, 3, RoundingMode.HALF_EVEN)
                            .multiply(integrationAmount);
                    orderItem.setIntegrationAmount(perAmount);
                }
            }
        }
    }

    private OmsOrder buildOrder(List<OmsOrderItem> items, OrderParam orderParam, UmsMember member) {
        UmsMemberReceiveAddress address = memberReceiveAddressService.getItem(orderParam.getMemberReceiveAddressId());

        OmsOrder order = OmsOrder.builder()
                // fillOrderBase
                .memberId(member.getId())
                .memberUsername(member.getUsername())
                .createTime(new Date())
                .payType(orderParam.getPayType())
                .sourceType(1)
                .status(0)
                .orderType(0)
                // fillOrderReceiver
                .receiverName(address.getName())
                .receiverPhone(address.getPhoneNumber())
                .receiverPostCode(address.getPostCode())
                .receiverProvince(address.getProvince())
                .receiverCity(address.getCity())
                .receiverRegion(address.getRegion())
                .receiverDetailAddress(address.getDetailAddress())
                // 基础状态
                .confirmStatus(0)
                .deleteStatus(0)
                .build();

        fillOrderAmount(order, items, orderParam); // 金额链
        order.setIntegration(calcGifIntegration(items));
        order.setGrowth(calcGiftGrowth(items));
        order.setOrderSn(generateOrderSn(order));
        fillAutoConfirmDay(order); // 自动收货天数
        return order;
    }

    private void fillOrderAmount(OmsOrder order, List<OmsOrderItem> items, OrderParam orderParam) {
        order.setDiscountAmount(new BigDecimal(0));
        order.setTotalAmount(calcTotalAmount(items));
        order.setFreightAmount(new BigDecimal(0));
        order.setPromotionAmount(calcPromotionAmount(items));
        order.setPromotionInfo(getOrderPromotionInfo(items));
        if (orderParam.getCouponId() == null) {
            order.setCouponAmount(new BigDecimal(0));
        } else {
            order.setCouponId(orderParam.getCouponId());
            order.setCouponAmount(calcCouponAmount(items));
        }
        if (orderParam.getUseIntegration() == null) {
            order.setIntegration(0);
            order.setIntegrationAmount(new BigDecimal(0));
        } else {
            order.setIntegration(orderParam.getUseIntegration());
            order.setIntegrationAmount(calcIntegrationAmount(items));
        }
        order.setPayAmount(calcPayAmount(order));
    }

    private void fillOrderBase(OmsOrder order, UmsMember member, OrderParam orderParam) {
        order.setMemberId(member.getId());
        order.setCreateTime(new Date());
        order.setMemberUsername(member.getUsername());
        // 支付方式：0->未支付；1->支付宝；2->微信
        order.setPayType(orderParam.getPayType());
        // 订单来源：0->PC订单；1->app订单
        order.setSourceType(1);
        // 订单状态：0->待付款；1->待发货；2->已发货；3->已完成；4->已关闭；5->无效订单
        order.setStatus(0);
        // 订单类型：0->正常订单；1->秒杀订单
        order.setOrderType(0);
    }

    private void fillOrderReceiver(OmsOrder order, OrderParam orderParam) {
        // 收货人信息：姓名、电话、邮编、地址
        UmsMemberReceiveAddress address = memberReceiveAddressService.getItem(orderParam.getMemberReceiveAddressId());
        order.setReceiverName(address.getName());
        order.setReceiverPhone(address.getPhoneNumber());
        order.setReceiverPostCode(address.getPostCode());
        order.setReceiverProvince(address.getProvince());
        order.setReceiverCity(address.getCity());
        order.setReceiverRegion(address.getRegion());
        order.setReceiverDetailAddress(address.getDetailAddress());
    }

    private void fillAutoConfirmDay(OmsOrder order) {
        List<OmsOrderSetting> orderSettings = orderSettingMapper.selectByExample(new OmsOrderSettingExample());
        if (CollUtil.isNotEmpty(orderSettings)) {
            order.setAutoConfirmDay(orderSettings.get(0).getConfirmOvertime());
        }
    }

    private void saveOrder(OmsOrder order, List<OmsOrderItem> items, OrderParam orderParam, UmsMember member) {
        // 先插订单拿自增ID，再补明细的orderId/orderSn
        orderMapper.insert(order);
        for (OmsOrderItem orderItem : items) {
            orderItem.setOrderId(order.getId());
            orderItem.setOrderSn(order.getOrderSn());
        }
        orderItemDao.insertList(items);
        if (orderParam.getCouponId() != null) {
            updateCouponStatus(orderParam.getCouponId(), member.getId(), 1);
        }
        if (orderParam.getUseIntegration() != null) {
            memberService.updateIntegration(member.getId(),
                    member.getIntegration() - orderParam.getUseIntegration());
        }
    }

    /**
     * 构建订单结果
     */
    private Map<String, Object> buildResult(OmsOrder order, List<OmsOrderItem> items) {
        Map<String, Object> result = new HashMap<>();
        result.put("order", order);
        result.put("orderItemList", items);
        return result;
    }

    @Override
    public Integer paySuccess(Long orderId, Integer payType) {
        // 修改订单支付状态
        OmsOrder order = new OmsOrder();
        order.setId(orderId);
        order.setStatus(1);
        order.setPaymentTime(new Date());
        order.setPayType(payType);
        OmsOrderExample orderExample = new OmsOrderExample();
        orderExample.createCriteria()
                .andIdEqualTo(order.getId())
                .andDeleteStatusEqualTo(0)
                .andStatusEqualTo(0);
        // 只修改未付款状态的订单
        int updateCount = orderMapper.updateByExampleSelective(order, orderExample);
        if (updateCount == 0) {
            Asserts.fail("订单不存在或订单状态不是未支付！");
        }
        // 恢复所有下单商品的锁定库存，扣减真实库存
        OmsOrderDetail orderDetail = portalOrderDao.getDetail(orderId);

        // 订单商品列表
        List<OmsOrderItem> itemList = orderDetail.getOrderItemList();

        // ★ 支付成功 = 把「锁定」转为「真实扣减」
        // updateSkuStock 在**同一条 UPDATE** 里同时执行 stock - qty 与 lock_stock - qty
        // （见 PortalOrderDao.xml），天然原子 → 不存在「先扣库存还是先释放锁」的顺序问题
        // （若拆成两条语句，则应「先扣 stock 再释放锁」：先释放会短暂放大可售库存）
        // ⚠️ 原来这里调的是 releaseSkuStockLock（只 lock_stock - qty，不动 stock）——
        // 那是「取消订单」用的 SQL，会导致已支付订单不消耗库存（详见实施日志「发现 4」）
        int count = portalOrderDao.updateSkuStock(itemList);
        if (count <= 0) {
            Asserts.fail("库存不足，无法扣减！");
        }

        return count;
    }

    @Override
    public Integer cancelTimeOutOrder() {
        Integer count = 0;
        OmsOrderSetting orderSetting = orderSettingMapper.selectByPrimaryKey(1L);
        // 查询超时、未支付的订单及订单详情
        List<OmsOrderDetail> timeOutOrders = portalOrderDao.getTimeOutOrders(orderSetting.getNormalOrderOvertime());
        if (CollectionUtils.isEmpty(timeOutOrders)) {
            return count;
        }
        // 修改订单状态为交易取消
        List<Long> ids = new ArrayList<>();
        for (OmsOrderDetail timeOutOrder : timeOutOrders) {
            ids.add(timeOutOrder.getId());
        }
        portalOrderDao.updateOrderStatus(ids, 4);
        for (OmsOrderDetail timeOutOrder : timeOutOrders) {
            // 解除订单商品库存锁定
            portalOrderDao.releaseSkuStockLock(timeOutOrder.getOrderItemList());
            // 修改优惠券使用状态
            updateCouponStatus(timeOutOrder.getCouponId(), timeOutOrder.getMemberId(), 0);
            // 返还使用积分
            if (timeOutOrder.getUseIntegration() != null) {
                UmsMember member = memberService.getById(timeOutOrder.getMemberId());
                memberService.updateIntegration(timeOutOrder.getMemberId(),
                        member.getIntegration() + timeOutOrder.getUseIntegration());
            }
        }
        return timeOutOrders.size();
    }

    @Override
    public void cancelOrder(Long orderId) {
        // ① 查询待取消的未付款订单
        OmsOrder cancelOrder = getPendingCancelOrder(orderId);
        if (cancelOrder == null) {
            return;
        }
        // ② 修改订单状态为取消
        cancelOrder.setStatus(4);
        orderMapper.updateByPrimaryKeySelective(cancelOrder);
        // ③ 解除订单商品库存锁定（DB 释放 + Redis 回补）
        releaseOrderStock(orderId);
        // ④ 修改优惠券使用状态
        updateCouponStatus(cancelOrder.getCouponId(), cancelOrder.getMemberId(), 0);
        // ⑤ 返还使用积分
        revertIntegration(cancelOrder);
    }

    /**
     * 查询待取消的未付款订单（仅 status=0 且未删除）
     */
    private OmsOrder getPendingCancelOrder(Long orderId) {
        OmsOrderExample example = new OmsOrderExample();
        example.createCriteria().andIdEqualTo(orderId).andStatusEqualTo(0).andDeleteStatusEqualTo(0);
        List<OmsOrder> cancelOrderList = orderMapper.selectByExample(example);
        return CollectionUtils.isEmpty(cancelOrderList) ? null : cancelOrderList.get(0);
    }

    /**
     * 解除订单商品库存锁定：DB 乐观释放 + Redis 预扣库存回补
     */
    private void releaseOrderStock(Long orderId) {
        OmsOrderItemExample orderItemExample = new OmsOrderItemExample();
        orderItemExample.createCriteria().andOrderIdEqualTo(orderId);
        List<OmsOrderItem> orderItemList = orderItemMapper.selectByExample(orderItemExample);
        if (CollectionUtils.isEmpty(orderItemList)) {
            return;
        }
        for (OmsOrderItem orderItem : orderItemList) {
            // Redis 回补预扣库存
            revertRedisStock(orderItem.getProductSkuId(), orderItem.getProductQuantity());
            // DB 释放锁定库存（乐观条件更新，防重复释放）
            int count = portalOrderDao.releaseStockBySkuId(orderItem.getProductSkuId(), orderItem.getProductQuantity());
            if (count == 0) {
                Asserts.fail("库存不足，无法释放！");
            }
        }
    }

    /**
     * 将优惠券信息更改为指定状态
     *
     * @param couponId  优惠券id
     * @param memberId  会员id
     * @param useStatus 0->未使用；1->已使用
     */
    private void updateCouponStatus(Long couponId, Long memberId, Integer useStatus) {
        if (couponId == null)
            return;
        // 查询第一张优惠券
        SmsCouponHistoryExample example = new SmsCouponHistoryExample();
        example.createCriteria().andMemberIdEqualTo(memberId)
                .andCouponIdEqualTo(couponId).andUseStatusEqualTo(useStatus == 0 ? 1 : 0);
        List<SmsCouponHistory> couponHistoryList = couponHistoryMapper.selectByExample(example);
        if (!CollectionUtils.isEmpty(couponHistoryList)) {
            SmsCouponHistory couponHistory = couponHistoryList.get(0);
            couponHistory.setUseTime(new Date());
            couponHistory.setUseStatus(useStatus);
            couponHistoryMapper.updateByPrimaryKeySelective(couponHistory);
        }
    }

    /**
     * 返还订单使用的积分
     */
    private void revertIntegration(OmsOrder cancelOrder) {
        if (cancelOrder.getUseIntegration() == null) {
            return;
        }
        UmsMember member = memberService.getById(cancelOrder.getMemberId());
        memberService.updateIntegration(cancelOrder.getMemberId(),
                member.getIntegration() + cancelOrder.getUseIntegration());
    }

    // 回补 1：DB 乐观锁失败（Redis 预扣成功但 DB 没锁上）→ lockStock 里 count==0 时
    private void revertRedisStock(Long skuId, Integer quantity) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(REVERT_STOCK_SCRIPT, Long.class);
        redisService.execute(script, Collections.singletonList(STOCK_KEY_PREFIX + skuId), quantity);
    }

    @Override
    public void sendDelayMessageCancelOrder(Long orderId) {
        // 获取订单超时时间
        OmsOrderSetting orderSetting = orderSettingMapper.selectByPrimaryKey(1L);
        long delayTimes = (long) orderSetting.getNormalOrderOvertime() * 60 * 1000;
        // 发送延迟消息
        cancelOrderSender.sendMessage(orderId, delayTimes);
    }

    @Override
    public void confirmReceiveOrder(Long orderId) {
        UmsMember member = memberService.getCurrentMember();

        // 安全写法：只查询【当前用户】的订单
        OmsOrder order = orderMapper.selectOrderByUserIdAndOrderId(member.getId(), orderId);

        if (order == null) {
            Asserts.fail("不能确认他人订单！");
        }

        if (order.getStatus() != 2) {
            Asserts.fail("该订单还未发货！");
        }

        order.setStatus(3);
        order.setConfirmStatus(1);
        order.setReceiveTime(new Date());
        orderMapper.updateByPrimaryKey(order);
    }

    @Override
    public CommonPage<OmsOrderDetail> list(Integer status, Integer pageNum, Integer pageSize) {
        if (status == -1) {
            status = null;
        }
        UmsMember member = memberService.getCurrentMember();
        PageHelper.startPage(pageNum, pageSize);
        OmsOrderExample orderExample = new OmsOrderExample();
        OmsOrderExample.Criteria criteria = orderExample.createCriteria();
        criteria.andDeleteStatusEqualTo(0)
                .andMemberIdEqualTo(member.getId());
        if (status != null) {
            criteria.andStatusEqualTo(status);
        }
        orderExample.setOrderByClause("create_time desc");
        List<OmsOrder> orderList = orderMapper.selectByExample(orderExample);
        CommonPage<OmsOrder> orderPage = CommonPage.restPage(orderList);
        // 设置分页信息
        CommonPage<OmsOrderDetail> resultPage = new CommonPage<>();
        resultPage.setPageNum(orderPage.getPageNum());
        resultPage.setPageSize(orderPage.getPageSize());
        resultPage.setTotal(orderPage.getTotal());
        resultPage.setTotalPage(orderPage.getTotalPage());
        if (CollUtil.isEmpty(orderList)) {
            return resultPage;
        }
        // 设置数据信息
        List<Long> orderIds = orderList.stream().map(OmsOrder::getId).collect(Collectors.toList());
        OmsOrderItemExample orderItemExample = new OmsOrderItemExample();
        orderItemExample.createCriteria().andOrderIdIn(orderIds);
        List<OmsOrderItem> orderItemList = orderItemMapper.selectByExample(orderItemExample);
        List<OmsOrderDetail> orderDetailList = new ArrayList<>();
        for (OmsOrder omsOrder : orderList) {
            OmsOrderDetail orderDetail = new OmsOrderDetail();
            BeanUtil.copyProperties(omsOrder, orderDetail);
            List<OmsOrderItem> relatedItemList = orderItemList.stream()
                    .filter(item -> item.getOrderId().equals(orderDetail.getId())).collect(Collectors.toList());
            orderDetail.setOrderItemList(relatedItemList);
            orderDetailList.add(orderDetail);
        }
        resultPage.setList(orderDetailList);
        return resultPage;
    }

    @Override
    public OmsOrderDetail detail(Long orderId) {
        OmsOrder omsOrder = orderMapper.selectByPrimaryKey(orderId);
        OmsOrderItemExample example = new OmsOrderItemExample();
        example.createCriteria().andOrderIdEqualTo(orderId);
        List<OmsOrderItem> orderItemList = orderItemMapper.selectByExample(example);
        OmsOrderDetail orderDetail = new OmsOrderDetail();
        BeanUtil.copyProperties(omsOrder, orderDetail);
        orderDetail.setOrderItemList(orderItemList);
        return orderDetail;
    }

    @Override
    public void deleteOrder(Long orderId) {
        UmsMember member = memberService.getCurrentMember();
        OmsOrder order = orderMapper.selectOrderByUserIdAndOrderId(member.getId(), orderId);

        if (order == null) {
            Asserts.fail("不能删除他人订单！");
        }

        if (order.getStatus() == 3 || order.getStatus() == 4) {
            order.setDeleteStatus(1);
            orderMapper.updateByPrimaryKey(order);
        } else {
            Asserts.fail("只能删除已完成或已关闭的订单！");
        }
    }

    @Override
    public void paySuccessByOrderSn(String orderSn, Integer payType) {
        OmsOrderExample example = new OmsOrderExample();
        example.createCriteria().andOrderSnEqualTo(orderSn).andStatusEqualTo(0).andDeleteStatusEqualTo(0);
        List<OmsOrder> orderList = orderMapper.selectByExample(example);
        if (CollUtil.isNotEmpty(orderList)) {
            OmsOrder order = orderList.get(0);
            paySuccess(order.getId(), payType);
        }
    }

    /**
     * 生成18位订单编号:8位日期+2位平台号码+2位支付方式+6位以上自增id
     */
    private String generateOrderSn(OmsOrder order) {
        StringBuilder sb = new StringBuilder();
        String date = new SimpleDateFormat("yyyyMMdd").format(new Date());
        String key = REDIS_DATABASE + ":" + REDIS_KEY_ORDER_ID + date;
        Long increment = redisService.incr(key, 1);
        sb.append(date);
        sb.append(String.format("%02d", order.getSourceType()));
        sb.append(String.format("%02d", order.getPayType()));
        String incrementStr = increment.toString();
        if (incrementStr.length() <= 6) {
            sb.append(String.format("%06d", increment));
        } else {
            sb.append(incrementStr);
        }
        return sb.toString();
    }

    /**
     * 从购物车中删除已下单的商品信息
     */
    private void deleteCartItemList(List<CartPromotionItem> cartPromotionItemList, UmsMember currentMember) {
        List<Long> ids = new ArrayList<>();
        for (CartPromotionItem cartPromotionItem : cartPromotionItemList) {
            ids.add(cartPromotionItem.getId());
        }
        cartItemService.delete(currentMember.getId(), ids);
    }

    /**
     * 计算该订单赠送的成长值
     */
    private Integer calcGiftGrowth(List<OmsOrderItem> orderItemList) {
        Integer sum = 0;
        for (OmsOrderItem orderItem : orderItemList) {
            sum = sum + orderItem.getGiftGrowth() * orderItem.getProductQuantity();
        }
        return sum;
    }

    /**
     * 计算该订单赠送的积分
     */
    private Integer calcGifIntegration(List<OmsOrderItem> orderItemList) {
        int sum = 0;
        for (OmsOrderItem orderItem : orderItemList) {
            sum += orderItem.getGiftIntegration() * orderItem.getProductQuantity();
        }
        return sum;
    }

    private void handleRealAmount(List<OmsOrderItem> orderItemList) {
        for (OmsOrderItem orderItem : orderItemList) {
            // 原价 - 促销优惠 - 优惠券抵扣 - 积分抵扣
            BigDecimal realAmount = orderItem.getProductPrice()
                    .subtract(orderItem.getPromotionAmount())
                    .subtract(orderItem.getCouponAmount())
                    .subtract(orderItem.getIntegrationAmount());
            orderItem.setRealAmount(realAmount);
        }
    }

    /**
     * 获取订单促销信息
     */
    private String getOrderPromotionInfo(List<OmsOrderItem> orderItemList) {
        StringBuilder sb = new StringBuilder();
        for (OmsOrderItem orderItem : orderItemList) {
            sb.append(orderItem.getPromotionName());
            sb.append(";");
        }
        String result = sb.toString();
        if (result.endsWith(";")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 计算订单应付金额
     */
    private BigDecimal calcPayAmount(OmsOrder order) {
        // 总金额+运费-促销优惠-优惠券优惠-积分抵扣
        BigDecimal payAmount = order.getTotalAmount()
                .add(order.getFreightAmount())
                .subtract(order.getPromotionAmount())
                .subtract(order.getCouponAmount())
                .subtract(order.getIntegrationAmount());
        return payAmount;
    }

    /**
     * 计算订单优惠券金额
     */
    private BigDecimal calcIntegrationAmount(List<OmsOrderItem> orderItemList) {
        BigDecimal integrationAmount = new BigDecimal(0);
        for (OmsOrderItem orderItem : orderItemList) {
            if (orderItem.getIntegrationAmount() != null) {
                integrationAmount = integrationAmount
                        .add(orderItem.getIntegrationAmount().multiply(new BigDecimal(orderItem.getProductQuantity())));
            }
        }
        return integrationAmount;
    }

    /**
     * 计算订单优惠券金额
     */
    private BigDecimal calcCouponAmount(List<OmsOrderItem> orderItemList) {
        BigDecimal couponAmount = new BigDecimal(0);
        for (OmsOrderItem orderItem : orderItemList) {
            if (orderItem.getCouponAmount() != null) {
                couponAmount = couponAmount
                        .add(orderItem.getCouponAmount().multiply(new BigDecimal(orderItem.getProductQuantity())));
            }
        }
        return couponAmount;
    }

    /**
     * 计算订单活动优惠
     */
    private BigDecimal calcPromotionAmount(List<OmsOrderItem> orderItemList) {
        BigDecimal promotionAmount = new BigDecimal(0);
        for (OmsOrderItem orderItem : orderItemList) {
            if (orderItem.getPromotionAmount() != null) {
                promotionAmount = promotionAmount
                        .add(orderItem.getPromotionAmount().multiply(new BigDecimal(orderItem.getProductQuantity())));
            }
        }
        return promotionAmount;
    }

    /**
     * 获取可用积分抵扣金额
     *
     * @param useIntegration 使用的积分数量
     * @param totalAmount    订单总金额
     * @param currentMember  使用的用户
     * @param hasCoupon      是否已经使用优惠券
     */
    private BigDecimal getUseIntegrationAmount(Integer useIntegration, BigDecimal totalAmount, UmsMember currentMember,
            boolean hasCoupon) {
        BigDecimal zeroAmount = new BigDecimal(0);
        // 判断用户是否有这么多积分
        if (useIntegration.compareTo(currentMember.getIntegration()) > 0) {
            return zeroAmount;
        }
        // 根据积分使用规则判断是否可用
        // 是否可与优惠券共用
        UmsIntegrationConsumeSetting integrationConsumeSetting = integrationConsumeSettingMapper.selectByPrimaryKey(1L);
        if (hasCoupon && integrationConsumeSetting.getCouponStatus().equals(0)) {
            // 不可与优惠券共用
            return zeroAmount;
        }
        // 是否达到最低使用积分门槛
        if (useIntegration.compareTo(integrationConsumeSetting.getUseUnit()) < 0) {
            return zeroAmount;
        }
        // 是否超过订单抵用最高百分比
        BigDecimal integrationAmount = new BigDecimal(useIntegration)
                .divide(new BigDecimal(integrationConsumeSetting.getUseUnit()), 2, RoundingMode.HALF_EVEN);
        BigDecimal maxPercent = new BigDecimal(integrationConsumeSetting.getMaxPercentPerOrder())
                .divide(new BigDecimal(100), 2, RoundingMode.HALF_EVEN);
        if (integrationAmount.compareTo(totalAmount.multiply(maxPercent)) > 0) {
            return zeroAmount;
        }
        return integrationAmount;
    }

    /**
     * 对优惠券优惠进行处理
     *
     * @param orderItemList       order_item列表
     * @param couponHistoryDetail 可用优惠券详情
     */
    private void handleCouponAmount(List<OmsOrderItem> orderItemList, SmsCouponHistoryDetail couponHistoryDetail) {
        SmsCoupon coupon = couponHistoryDetail.getCoupon();
        if (coupon.getUseType().equals(0)) {
            // 全场通用
            calcPerCouponAmount(orderItemList, coupon);
        } else if (coupon.getUseType().equals(1)) {
            // 指定分类
            List<OmsOrderItem> couponOrderItemList = getCouponOrderItemByRelation(couponHistoryDetail, orderItemList,
                    0);
            calcPerCouponAmount(couponOrderItemList, coupon);
        } else if (coupon.getUseType().equals(2)) {
            // 指定商品
            List<OmsOrderItem> couponOrderItemList = getCouponOrderItemByRelation(couponHistoryDetail, orderItemList,
                    1);
            calcPerCouponAmount(couponOrderItemList, coupon);
        }
    }

    /**
     * 对每个下单商品进行优惠券金额分摊的计算
     *
     * @param orderItemList 可用优惠券的下单商品商品
     */
    private void calcPerCouponAmount(List<OmsOrderItem> orderItemList, SmsCoupon coupon) {
        BigDecimal totalAmount = calcTotalAmount(orderItemList);
        for (OmsOrderItem orderItem : orderItemList) {
            // (商品价格 / 可用商品总价) * 优惠券面额
            BigDecimal couponAmount = orderItem.getProductPrice().divide(totalAmount, 3, RoundingMode.HALF_EVEN)
                    .multiply(coupon.getAmount());
            orderItem.setCouponAmount(couponAmount);
        }
    }

    /**
     * 获取与优惠券有关系的下单商品
     *
     * @param couponHistoryDetail 优惠券详情
     * @param orderItemList       下单商品
     * @param type                使用关系类型：0->相关分类；1->指定商品
     */
    private List<OmsOrderItem> getCouponOrderItemByRelation(SmsCouponHistoryDetail couponHistoryDetail,
            List<OmsOrderItem> orderItemList, int type) {
        List<OmsOrderItem> result = new ArrayList<>();
        if (type == 0) {
            List<Long> categoryIdList = new ArrayList<>();
            for (SmsCouponProductCategoryRelation couponProductCategoryRelation : couponHistoryDetail
                    .getCategoryRelationList()) {
                categoryIdList.add(couponProductCategoryRelation.getProductCategoryId());
            }
            for (OmsOrderItem orderItem : orderItemList) {
                if (categoryIdList.contains(orderItem.getProductCategoryId())) {
                    result.add(orderItem);
                } else {
                    orderItem.setCouponAmount(new BigDecimal(0));
                }
            }
        } else if (type == 1) {
            List<Long> productIdList = new ArrayList<>();
            for (SmsCouponProductRelation couponProductRelation : couponHistoryDetail.getProductRelationList()) {
                productIdList.add(couponProductRelation.getProductId());
            }
            for (OmsOrderItem orderItem : orderItemList) {
                if (productIdList.contains(orderItem.getProductId())) {
                    result.add(orderItem);
                } else {
                    orderItem.setCouponAmount(new BigDecimal(0));
                }
            }
        }
        return result;
    }

    /**
     * 获取该用户可以使用的优惠券
     *
     * @param cartPromotionItemList 购物车优惠列表
     * @param couponId              使用优惠券id
     */
    private SmsCouponHistoryDetail getUseCoupon(List<CartPromotionItem> cartPromotionItemList, Long couponId) {
        List<SmsCouponHistoryDetail> couponHistoryDetailList = memberCouponService.listCart(cartPromotionItemList, 1);
        for (SmsCouponHistoryDetail couponHistoryDetail : couponHistoryDetailList) {
            if (couponHistoryDetail.getCoupon().getId().equals(couponId)) {
                return couponHistoryDetail;
            }
        }
        return null;
    }

    /**
     * 计算总金额
     */
    private BigDecimal calcTotalAmount(List<OmsOrderItem> orderItemList) {
        BigDecimal totalAmount = new BigDecimal("0");
        for (OmsOrderItem item : orderItemList) {
            totalAmount = totalAmount.add(item.getProductPrice().multiply(new BigDecimal(item.getProductQuantity())));
        }
        return totalAmount;
    }

    /**
     * 锁定下单商品的所有库存
     */
    private void lockStock(List<CartPromotionItem> cartPromotionItemList) {
        for (CartPromotionItem cartPromotionItem : cartPromotionItemList) {
            // DB 乐观锁 CAS 原子扣减：WHERE lock_stock + qty <= stock 保证并发不超卖
            int count = portalOrderDao.lockStockBySkuId(cartPromotionItem.getProductSkuId(),
                    cartPromotionItem.getQuantity());
            if (count == 0) {
                Asserts.fail("库存不足，无法下单");
            }
        }
    }

    /**
     * 计算购物车中商品的价格
     */
    private ConfirmOrderResult.CalcAmount calcCartAmount(List<CartPromotionItem> cartPromotionItemList) {
        ConfirmOrderResult.CalcAmount calcAmount = new ConfirmOrderResult.CalcAmount();
        calcAmount.setFreightAmount(new BigDecimal(0));
        BigDecimal totalAmount = new BigDecimal("0");
        BigDecimal promotionAmount = new BigDecimal("0");
        for (CartPromotionItem cartPromotionItem : cartPromotionItemList) {
            totalAmount = totalAmount
                    .add(cartPromotionItem.getPrice().multiply(new BigDecimal(cartPromotionItem.getQuantity())));
            promotionAmount = promotionAmount
                    .add(cartPromotionItem.getReduceAmount().multiply(new BigDecimal(cartPromotionItem.getQuantity())));
        }
        calcAmount.setTotalAmount(totalAmount);
        calcAmount.setPromotionAmount(promotionAmount);
        calcAmount.setPayAmount(totalAmount.subtract(promotionAmount));
        return calcAmount;
    }

}
