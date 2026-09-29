package com.macro.mall.controller;

import cn.hutool.core.collection.CollUtil;
import com.macro.mall.dao.CouponReceiveLogDao;
import com.macro.mall.dao.SmsCouponReceiveDao;
import com.macro.mall.mapper.PmsProductMapper;
import com.macro.mall.mapper.SmsCouponMapper;
import com.macro.mall.mapper.SmsCouponProductCategoryRelationMapper;
import com.macro.mall.mapper.SmsCouponProductRelationMapper;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.SmsCoupon;
import com.macro.mall.model.SmsCouponExample;
import com.macro.mall.model.SmsCouponProductCategoryRelation;
import com.macro.mall.model.SmsCouponProductCategoryRelationExample;
import com.macro.mall.model.SmsCouponProductRelation;
import com.macro.mall.model.SmsCouponProductRelationExample;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 优惠券模板域内部接口（仅供服务间 Feign 调用，不对外暴露）。
 *
 * <p>
 * 拆库后的边界：
 * <ul>
 * <li>**券模板**（sms_coupon 及其商品/分类关联表）留在本服务 —— 后台券管理
 * {@code SmsCouponController} 也在这里，读写都是本地事务。</li>
 * <li>**会员领券记录**（sms_coupon_history）归 mall-order（会员域）——
 * 下单核销券必须与订单在同一个本地事务里，这是拆库时「按事务边界切」的典型例子。</li>
 * </ul>
 * 因此 mall-order 侧的「我的优惠券 / 确认单可用券」需要跨服务读券模板，
 * 由本接口提供原语查询，调用方在 Java 里组装「领券记录 + 券模板 + 关联范围」。
 */
@RestController
@RequestMapping("/internal/coupon")
@Tag(name = "CouponInternalController", description = "优惠券模板域内部接口")
public class CouponInternalController {
    @Autowired
    private SmsCouponMapper couponMapper;
    @Autowired
    private SmsCouponProductRelationMapper couponProductRelationMapper;
    @Autowired
    private SmsCouponProductCategoryRelationMapper couponProductCategoryRelationMapper;
    @Autowired
    private SmsCouponReceiveDao couponReceiveDao;
    @Autowired
    private CouponReceiveLogDao couponReceiveLogDao;
    @Autowired
    private PmsProductMapper productMapper;

    /**
     * 按 id 批量取券模板
     */
    @PostMapping("/listByIds")
    public List<SmsCoupon> listByIds(@RequestBody List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        SmsCouponExample example = new SmsCouponExample();
        example.createCriteria().andIdIn(ids);
        return couponMapper.selectByExample(example);
    }

    /**
     * 按券 id 批量取「指定商品」关联（use_type=2 场景）
     */
    @PostMapping("/listProductRelationByCouponIds")
    public List<SmsCouponProductRelation> listProductRelationByCouponIds(@RequestBody List<Long> couponIds) {
        if (CollectionUtils.isEmpty(couponIds)) {
            return Collections.emptyList();
        }
        SmsCouponProductRelationExample example = new SmsCouponProductRelationExample();
        example.createCriteria().andCouponIdIn(couponIds);
        return couponProductRelationMapper.selectByExample(example);
    }

    /**
     * 按券 id 批量取「指定分类」关联（use_type=1 场景）
     */
    @PostMapping("/listCategoryRelationByCouponIds")
    public List<SmsCouponProductCategoryRelation> listCategoryRelationByCouponIds(@RequestBody List<Long> couponIds) {
        if (CollectionUtils.isEmpty(couponIds)) {
            return Collections.emptyList();
        }
        SmsCouponProductCategoryRelationExample example = new SmsCouponProductCategoryRelationExample();
        example.createCriteria().andCouponIdIn(couponIds);
        return couponProductCategoryRelationMapper.selectByExample(example);
    }

    /**
     * 领券时原子扣减券数量；返回 0 表示券已领完（调用方据此回滚本地领券记录）。
     *
     * <p>
     * ★ **消费端幂等**：{@code requestId} 是上游 Outbox 的消息 ID。Outbox 只保证
     * 「至少一次投递」，重复投递就靠这里去重 —— 先抢占幂等键，抢不到说明已处理过，
     * 直接返回上次的结果，**绝不重复扣减**。抢占与扣减在同一个本地事务里，
     * 所以不会出现「记了幂等键却没扣减」的中间态。
     */
    @PostMapping("/decreaseCount")
    @Transactional(rollbackFor = Exception.class)
    public Integer decreaseCount(@RequestParam("couponId") Long couponId,
            @RequestParam("requestId") String requestId) {
        if (couponReceiveLogDao.tryInsert(requestId, couponId) == 0) {
            Integer previous = couponReceiveLogDao.selectResult(requestId);
            return previous != null ? previous : 0;
        }
        int result = couponReceiveDao.decreaseCount(couponId);
        couponReceiveLogDao.updateResult(requestId, result);
        return result;
    }

    /**
     * 获取某商品可领取的优惠券（原 mall-portal 的
     * {@code UmsMemberCouponServiceImpl.listByProduct}）。
     *
     * <p>
     * 这段逻辑只用到商品库的表（券模板、券-商品/分类关联、商品分类），
     * 因此**整体下沉到商品服务**，订单服务侧只保留一行转发 ——
     * 「能在一个服务里就近查完的，就不要跨服务拼」。
     */
    @PostMapping("/listByProduct")
    public List<SmsCoupon> listByProduct(@RequestParam("productId") Long productId) {
        List<Long> allCouponIds = new ArrayList<>();
        // 指定商品可用的券（use_type=2）
        SmsCouponProductRelationExample cprExample = new SmsCouponProductRelationExample();
        cprExample.createCriteria().andProductIdEqualTo(productId);
        List<SmsCouponProductRelation> cprList = couponProductRelationMapper.selectByExample(cprExample);
        if (CollUtil.isNotEmpty(cprList)) {
            allCouponIds.addAll(cprList.stream()
                    .map(SmsCouponProductRelation::getCouponId)
                    .collect(Collectors.toList()));
        }
        // 指定分类可用的券（use_type=1）
        PmsProduct product = productMapper.selectByPrimaryKey(productId);
        if (product != null) {
            SmsCouponProductCategoryRelationExample cpcrExample = new SmsCouponProductCategoryRelationExample();
            cpcrExample.createCriteria().andProductCategoryIdEqualTo(product.getProductCategoryId());
            List<SmsCouponProductCategoryRelation> cpcrList = couponProductCategoryRelationMapper
                    .selectByExample(cpcrExample);
            if (CollUtil.isNotEmpty(cpcrList)) {
                allCouponIds.addAll(cpcrList.stream()
                        .map(SmsCouponProductCategoryRelation::getCouponId)
                        .collect(Collectors.toList()));
            }
        }
        // 有效期内：全场通用券 + 命中的定向券
        Date now = new Date();
        SmsCouponExample couponExample = new SmsCouponExample();
        couponExample.createCriteria().andEndTimeGreaterThan(now)
                .andStartTimeLessThan(now)
                .andUseTypeEqualTo(0);
        if (CollUtil.isNotEmpty(allCouponIds)) {
            couponExample.or(couponExample.createCriteria()
                    .andEndTimeGreaterThan(now)
                    .andStartTimeLessThan(now)
                    .andUseTypeNotEqualTo(0)
                    .andIdIn(allCouponIds));
        }
        return couponMapper.selectByExample(couponExample);
    }
}
