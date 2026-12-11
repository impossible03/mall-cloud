package com.macro.mall.infrastructure.feign;

import com.macro.mall.model.PmsSkuStock;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 调用 mall-order 的 sku 内部接口（拆库后 {@code pms_sku_stock} 在订单库）。
 *
 * <p>
 * 契约实现方：{@code mall-order} 的 {@code SkuInternalController}（路径
 * {@code /internal/sku}）。
 *
 * <p>
 * ⚠️ 两个容易忽略的点：
 * <ol>
 * <li>{@code name = "mall-order"} 走**服务发现**（lb://），不需要写死 IP 端口；</li>
 * <li>返回类型直接用 mall-mbg 的实体 —— 两个服务共用 mall-mbg（过渡期），
 * 所以不需要额外定义 DTO。理想做法是独立的 api 契约模块，已记入待办。</li>
 * </ol>
 *
 * <p>
 * ★ {@code fallbackFactory}：订单服务不可用时的降级逻辑见
 * {@link OrderSkuClientFallback} —— 读返回空集合、**写直接抛异常**（不能假装写成功）。
 * 生效前提是 yml 里开了 {@code feign.sentinel.enabled: true}。
 */
@FeignClient(name = "mall-order", path = "/internal/sku", contextId = "orderSkuClient", fallbackFactory = OrderSkuClientFallback.class)
public interface OrderSkuClient {

    /** 按商品 ID 查 sku 列表 */
    @PostMapping("/listByProductId")
    List<PmsSkuStock> listByProductId(@RequestParam("productId") Long productId);

    /** 批量新增 */
    @PostMapping("/batchInsert")
    Integer batchInsert(@RequestBody List<PmsSkuStock> skuList);

    /** 批量更新（按主键选择性更新） */
    @PostMapping("/batchUpdate")
    Integer batchUpdate(@RequestBody List<PmsSkuStock> skuList);

    /** 按主键批量删除 */
    @PostMapping("/batchDelete")
    Integer batchDelete(@RequestBody List<Long> ids);

    /** 按商品 ID 删除全部 sku */
    @PostMapping("/deleteByProductId")
    Integer deleteByProductId(@RequestParam("productId") Long productId);
}