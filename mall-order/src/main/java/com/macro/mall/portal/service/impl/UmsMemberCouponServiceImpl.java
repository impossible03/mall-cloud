package com.macro.mall.portal.service.impl;

import cn.hutool.core.collection.CollUtil;
import com.macro.mall.common.exception.Asserts;
import com.macro.mall.mapper.SmsCouponHistoryMapper;
import com.macro.mall.model.SmsCoupon;
import com.macro.mall.model.SmsCouponHistory;
import com.macro.mall.model.SmsCouponHistoryExample;
import com.macro.mall.model.SmsCouponProductCategoryRelation;
import com.macro.mall.model.SmsCouponProductRelation;
import com.macro.mall.model.UmsMember;
import com.macro.mall.infrastructure.feign.CouponInternalClient;
import com.macro.mall.infrastructure.outbox.OutboxService;
import com.macro.mall.infrastructure.mq.CouponDeductHandler;
import com.macro.mall.portal.domain.CartPromotionItem;
import com.macro.mall.portal.domain.SmsCouponHistoryDetail;
import com.macro.mall.portal.service.UmsMemberCouponService;
import com.macro.mall.portal.service.UmsMemberService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;

/**
 * 会员优惠券管理Service实现类
 * Created by macro on 2018/8/29.
 *
 * <p>
 * ★ 拆库边界（这个类是拆库改造最典型的例子，值得对照单体版本看）：
 * <ul>
 * <li>**领券记录** {@code sms_coupon_history} 在本服务（订单库）——
 * 因为「下单核销券」必须和订单处于同一个本地事务。</li>
 * <li>**券模板** {@code sms_coupon} 及商品/分类关联表在商品库 ——
 * 它们属于营销配置，后台管理端在商品服务。</li>
 * </ul>
 * 结果：「我的优惠券」这类查询变成「本地查记录 + Feign 查模板 + Java 组装」；
 * 原来一条 LEFT JOIN 能解决的事，现在要三次批量 Feign + 内存拼装。
 */
@Service
public class UmsMemberCouponServiceImpl implements UmsMemberCouponService {
    @Autowired
    private UmsMemberService memberService;
    /**
     * ★ 领券记录在订单库 → 本地读写
     */
    @Autowired
    private SmsCouponHistoryMapper couponHistoryMapper;
    /**
     * ★ 券模板（sms_coupon 及关联表）在商品库 → Feign 读 / 领券扣减
     */
    @Autowired
    private CouponInternalClient couponInternalClient;
    /**
     * ★ 本地消息表（Outbox）：解决「领券记录在本地订单库、券模板数量在商品库」的跨服务一致性。
     */
    @Autowired
    private OutboxService outboxService;
    @Autowired
    private CouponDeductHandler couponDeductHandler;

    @Override
    @Transactional
    public void add(Long couponId) {
        UmsMember currentMember = memberService.getCurrentMember();
        // 获取优惠券信息，判断数量（券模板在商品库 → Feign 取）
        SmsCoupon coupon = getCouponById(couponId);
        if (coupon == null) {
            Asserts.fail("优惠券不存在");
        }
        if (coupon.getCount() <= 0) {
            Asserts.fail("优惠券已经领完了");
        }
        Date now = new Date();
        if (now.before(coupon.getEnableTime())) {
            Asserts.fail("优惠券还没到领取时间");
        }
        // 判断用户领取的优惠券数量是否超过限制（领券记录在本地）
        SmsCouponHistoryExample couponHistoryExample = new SmsCouponHistoryExample();
        couponHistoryExample.createCriteria().andCouponIdEqualTo(couponId).andMemberIdEqualTo(currentMember.getId());
        long count = couponHistoryMapper.countByExample(couponHistoryExample);
        if (count >= coupon.getPerLimit()) {
            Asserts.fail("您已经领取过该优惠券");
        }
        // 生成领取优惠券历史
        SmsCouponHistory couponHistory = new SmsCouponHistory();
        couponHistory.setCouponId(couponId);
        couponHistory.setCouponCode(generateCouponCode(currentMember.getId()));
        couponHistory.setCreateTime(now);
        couponHistory.setMemberId(currentMember.getId());
        couponHistory.setMemberNickname(currentMember.getNickname());
        // 主动领取
        couponHistory.setGetType(1);
        // 未使用
        couponHistory.setUseStatus(0);
        couponHistoryMapper.insert(couponHistory);
        // 修改优惠券表的数量、领取数量。
        // ★ 拆库后「券数量扣减」在商品库，本方法上的 @Transactional 管不到它 ——
        // 改为 Outbox：把「扣减」登记成一条待投递消息，与领券记录处于**同一个本地事务**（同生共死），
        // 事务提交后异步投递；投递失败由 OutboxRetryTask 定时重试，
        // 重复投递由商品服务的 requestId 幂等去重。
        // ⚠️ 代价：不再同步失败 —— 并发抢到最后一张券时，用户会「先领到、随后被回滚」
        // （见 CouponDeductHandler.compensate）。上面 `coupon.getCount() <= 0` 的读校验
        // 已挡掉绝大多数「券确实已领完」的情况，剩下的只有并发窗口。
        Long messageId = outboxService.prepare(
                CouponDeductHandler.TOPIC,
                couponId + ":" + currentMember.getId(),
                couponDeductHandler.toJson(couponId, couponHistory.getId()));
        outboxService.dispatchAfterCommit(messageId);
    }

    /**
     * 16位优惠码生成：时间戳后8位+4位随机数+用户id后4位
     */
    private String generateCouponCode(Long memberId) {
        StringBuilder sb = new StringBuilder();
        Long currentTimeMillis = System.currentTimeMillis();
        String timeMillisStr = currentTimeMillis.toString();
        sb.append(timeMillisStr.substring(timeMillisStr.length() - 8));
        for (int i = 0; i < 4; i++) {
            sb.append(new Random().nextInt(10));
        }
        String memberIdStr = memberId.toString();
        if (memberIdStr.length() <= 4) {
            sb.append(String.format("%04d", memberId));
        } else {
            sb.append(memberIdStr.substring(memberIdStr.length() - 4));
        }
        return sb.toString();
    }

    @Override
    public List<SmsCouponHistory> listHistory(Integer useStatus) {
        UmsMember currentMember = memberService.getCurrentMember();
        SmsCouponHistoryExample couponHistoryExample = new SmsCouponHistoryExample();
        SmsCouponHistoryExample.Criteria criteria = couponHistoryExample.createCriteria();
        criteria.andMemberIdEqualTo(currentMember.getId());
        if (useStatus != null) {
            criteria.andUseStatusEqualTo(useStatus);
        }
        return couponHistoryMapper.selectByExample(couponHistoryExample);
    }

    @Override
    public List<SmsCouponHistoryDetail> listCart(List<CartPromotionItem> cartItemList, Integer type) {
        UmsMember currentMember = memberService.getCurrentMember();
        Date now = new Date();
        // 获取该用户所有未使用优惠券（本地领券记录 + Feign 券模板，应用层组装）
        List<SmsCouponHistoryDetail> allList = listUnusedDetail(currentMember.getId());
        // 根据优惠券使用类型来判断优惠券是否可用
        List<SmsCouponHistoryDetail> enableList = new ArrayList<>();
        List<SmsCouponHistoryDetail> disableList = new ArrayList<>();
        for (SmsCouponHistoryDetail couponHistoryDetail : allList) {
            Integer useType = couponHistoryDetail.getCoupon().getUseType();
            BigDecimal minPoint = couponHistoryDetail.getCoupon().getMinPoint();
            Date endTime = couponHistoryDetail.getCoupon().getEndTime();
            if (useType.equals(0)) {
                // 0 -> 全场通用
                // 判断是否满足优惠起点
                // 计算购物车商品的总价
                BigDecimal totalAmount = calcTotalAmount(cartItemList);
                if (now.before(endTime) && totalAmount.subtract(minPoint).floatValue() >= 0) {
                    enableList.add(couponHistoryDetail);
                } else {
                    disableList.add(couponHistoryDetail);
                }
            } else if (useType.equals(1)) {
                // 1 -> 指定分类
                // 计算指定分类商品的总价
                List<Long> productCategoryIds = new ArrayList<>();
                for (SmsCouponProductCategoryRelation categoryRelation : couponHistoryDetail
                        .getCategoryRelationList()) {
                    productCategoryIds.add(categoryRelation.getProductCategoryId());
                }
                BigDecimal totalAmount = calcTotalAmountByproductCategoryId(cartItemList, productCategoryIds);
                if (now.before(endTime) && totalAmount.floatValue() > 0
                        && totalAmount.subtract(minPoint).floatValue() >= 0) {
                    enableList.add(couponHistoryDetail);
                } else {
                    disableList.add(couponHistoryDetail);
                }
            } else if (useType.equals(2)) {
                // 2 -> 指定商品
                // 计算指定商品的总价
                List<Long> productIds = new ArrayList<>();
                for (SmsCouponProductRelation productRelation : couponHistoryDetail.getProductRelationList()) {
                    productIds.add(productRelation.getProductId());
                }
                BigDecimal totalAmount = calcTotalAmountByProductId(cartItemList, productIds);
                if (now.before(endTime) && totalAmount.floatValue() > 0
                        && totalAmount.subtract(minPoint).floatValue() >= 0) {
                    enableList.add(couponHistoryDetail);
                } else {
                    disableList.add(couponHistoryDetail);
                }
            }
        }
        if (type.equals(1)) {
            return enableList;
        } else {
            return disableList;
        }
    }

    @Override
    public List<SmsCoupon> listByProduct(Long productId) {
        // ★ 该逻辑只用到商品库的表，已整体下沉到商品服务（本地转发一行）
        return couponInternalClient.listByProduct(productId);
    }

    @Override
    public List<SmsCoupon> list(Integer useStatus) {
        UmsMember member = memberService.getCurrentMember();
        // 1. 本地：我的领券记录（原 SQL 的 FROM sms_coupon_history ch）
        SmsCouponHistoryExample example = new SmsCouponHistoryExample();
        SmsCouponHistoryExample.Criteria criteria = example.createCriteria().andMemberIdEqualTo(member.getId());
        if (useStatus != null) {
            criteria.andUseStatusEqualTo(useStatus);
        }
        List<SmsCouponHistory> historyList = couponHistoryMapper.selectByExample(example);
        if (CollUtil.isEmpty(historyList)) {
            return new ArrayList<>();
        }
        // 2. 远程：券模板（原 SQL 的 JOIN sms_coupon c）
        List<Long> couponIds = historyList.stream()
                .map(SmsCouponHistory::getCouponId)
                .distinct()
                .collect(Collectors.toList());
        List<SmsCoupon> couponList = couponInternalClient.listByIds(couponIds);
        // 3. 原 SQL 里作用在券上的时间过滤条件，去掉 JOIN 后只能在应用层补
        Date now = new Date();
        if (useStatus != null && useStatus == 2) {
            // 已过期：NOW() > c.end_time
            return couponList.stream()
                    .filter(coupon -> now.after(coupon.getEndTime()))
                    .collect(Collectors.toList());
        }
        if (useStatus != null) {
            // 未过期：NOW() > c.start_time AND c.end_time > NOW()
            return couponList.stream()
                    .filter(coupon -> now.after(coupon.getStartTime()) && coupon.getEndTime().after(now))
                    .collect(Collectors.toList());
        }
        // useStatus 为空时原 SQL 不加时间条件
        return couponList;
    }

    /**
     * 组装「未使用的领券记录 + 券模板 + 券的商品/分类范围」，替代单体里的
     * {@code SmsCouponHistoryDao.getDetailList}（那条 SQL 跨了两个库，拆库后无法执行）。
     *
     * <p>
     * 性能考虑：三个远程查询都按 couponIds **批量**取，再在内存里分组，
     * 避免每条记录各调一次 Feign（N+1）。
     */
    private List<SmsCouponHistoryDetail> listUnusedDetail(Long memberId) {
        SmsCouponHistoryExample historyExample = new SmsCouponHistoryExample();
        historyExample.createCriteria().andMemberIdEqualTo(memberId).andUseStatusEqualTo(0);
        List<SmsCouponHistory> historyList = couponHistoryMapper.selectByExample(historyExample);
        if (CollUtil.isEmpty(historyList)) {
            return new ArrayList<>();
        }
        List<Long> couponIds = historyList.stream()
                .map(SmsCouponHistory::getCouponId)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, SmsCoupon> couponMap = couponInternalClient.listByIds(couponIds).stream()
                .collect(Collectors.toMap(SmsCoupon::getId, coupon -> coupon, (a, b) -> a));
        // 券的商品范围，根据优惠卷id分组，避免 N+1 查询
        Map<Long, List<SmsCouponProductRelation>> productRelationMap = couponInternalClient
                .listProductRelationByCouponIds(couponIds).stream()
                .collect(Collectors.groupingBy(SmsCouponProductRelation::getCouponId));
        // 券的商品分类范围，根据优惠卷id分组，避免 N+1 查询
        Map<Long, List<SmsCouponProductCategoryRelation>> categoryRelationMap = couponInternalClient
                .listCategoryRelationByCouponIds(couponIds).stream()
                .collect(Collectors.groupingBy(SmsCouponProductCategoryRelation::getCouponId));
        List<SmsCouponHistoryDetail> result = new ArrayList<>();
        for (SmsCouponHistory history : historyList) {
            SmsCoupon coupon = couponMap.get(history.getCouponId());
            if (coupon == null) {
                // 券模板已被后台删除：跳过（原 SQL 的 LEFT JOIN 会给出 coupon=null，下游直接 NPE）
                continue;
            }
            SmsCouponHistoryDetail detail = new SmsCouponHistoryDetail();
            BeanUtils.copyProperties(history, detail);
            detail.setCoupon(coupon);
            detail.setProductRelationList(productRelationMap.getOrDefault(history.getCouponId(), new ArrayList<>()));
            detail.setCategoryRelationList(categoryRelationMap.getOrDefault(history.getCouponId(), new ArrayList<>()));
            result.add(detail);
        }
        return result;
    }

    /**
     * 按 id 取单个券模板（Feign 的 default 方法式封装，调用方不必关心批量接口）
     */
    private SmsCoupon getCouponById(Long couponId) {
        List<SmsCoupon> couponList = couponInternalClient.listByIds(java.util.Collections.singletonList(couponId));
        return couponList.isEmpty() ? null : couponList.get(0);
    }

    private BigDecimal calcTotalAmount(List<CartPromotionItem> cartItemList) {
        BigDecimal total = new BigDecimal("0");
        for (CartPromotionItem item : cartItemList) {
            BigDecimal realPrice = item.getPrice().subtract(item.getReduceAmount());
            total = total.add(realPrice.multiply(new BigDecimal(item.getQuantity())));
        }
        return total;
    }

    private BigDecimal calcTotalAmountByproductCategoryId(List<CartPromotionItem> cartItemList,
            List<Long> productCategoryIds) {
        BigDecimal total = new BigDecimal("0");
        for (CartPromotionItem item : cartItemList) {
            if (productCategoryIds.contains(item.getProductCategoryId())) {
                BigDecimal realPrice = item.getPrice().subtract(item.getReduceAmount());
                total = total.add(realPrice.multiply(new BigDecimal(item.getQuantity())));
            }
        }
        return total;
    }

    private BigDecimal calcTotalAmountByProductId(List<CartPromotionItem> cartItemList, List<Long> productIds) {
        BigDecimal total = new BigDecimal("0");
        for (CartPromotionItem item : cartItemList) {
            if (productIds.contains(item.getProductId())) {
                BigDecimal realPrice = item.getPrice().subtract(item.getReduceAmount());
                total = total.add(realPrice.multiply(new BigDecimal(item.getQuantity())));
            }
        }
        return total;
    }

}
