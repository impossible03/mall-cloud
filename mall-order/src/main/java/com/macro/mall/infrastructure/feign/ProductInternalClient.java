package com.macro.mall.infrastructure.feign;

import com.macro.mall.model.PmsBrand;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductFullReduction;
import com.macro.mall.model.PmsProductLadder;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Collections;
import java.util.List;

/**
 * 商品服务（mall-product）内部接口客户端。
 *
 * <p>
 * 拆库后商品相关的表都在商品库，订单服务侧的购物车、促销算价、会员收藏/浏览/关注
 * 都需要读它们 —— 走 Feign 而不是跨库直连，这是「数据自治」的代价与收益：
 * 多了一次网络调用，但换来了两库结构可独立演进、服务可独立部署。
 *
 * <p>
 * {@code contextId} 不能省：同一个服务名（mall-product）有多个 Feign 接口时，
 * 默认 bean 名会冲突（都叫 mall-product），必须靠 contextId 区分。
 *
 * <p>
 * {@code fallbackFactory}：商品服务不可用（宕机/超时/熔断）时走降级逻辑，
 * 本接口全是读操作 → 降级返回空集合（详见 {@link ProductInternalClientFallback}）。
 * ⚠️ 生效前提：yml 里要开 {@code feign.sentinel.enabled: true}，否则 fallback 不会被调用。
 */
@FeignClient(name = "mall-product", path = "/internal/product", contextId = "productInternalClient",
        fallbackFactory = ProductInternalClientFallback.class)
public interface ProductInternalClient {
    /**
     * 按 id 批量取商品
     */
    @PostMapping("/listByIds")
    List<PmsProduct> listByIds(@RequestBody List<Long> ids);

    /**
     * 按商品属性分类 id 批量取规格属性（type=0，按 sort 倒序）
     */
    @PostMapping("/listAttributeByCategoryIds")
    List<PmsProductAttribute> listAttributeByCategoryIds(@RequestBody List<Long> categoryIds);

    /**
     * 按商品 id 批量取阶梯（打折）促销
     */
    @PostMapping("/listLadderByProductIds")
    List<PmsProductLadder> listLadderByProductIds(@RequestBody List<Long> productIds);

    /**
     * 按商品 id 批量取满减促销
     */
    @PostMapping("/listFullReductionByProductIds")
    List<PmsProductFullReduction> listFullReductionByProductIds(@RequestBody List<Long> productIds);

    /**
     * 按 id 批量取品牌
     */
    @PostMapping("/brandListByIds")
    List<PmsBrand> brandListByIds(@RequestBody List<Long> ids);

    /**
     * 便捷方法：按 id 取单个商品（Feign 的 default 方法只走本地逻辑，不会发起额外请求）
     */
    default PmsProduct getById(Long id) {
        if (id == null) {
            return null;
        }
        List<PmsProduct> list = listByIds(Collections.singletonList(id));
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 便捷方法：按 id 取单个品牌
     */
    default PmsBrand getBrandById(Long id) {
        if (id == null) {
            return null;
        }
        List<PmsBrand> list = brandListByIds(Collections.singletonList(id));
        return list.isEmpty() ? null : list.get(0);
    }
}
