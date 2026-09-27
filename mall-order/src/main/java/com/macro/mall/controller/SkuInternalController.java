package com.macro.mall.controller;

import com.macro.mall.mapper.PmsSkuStockMapper;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.model.PmsSkuStockExample;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * sku 库存的**内部接口** —— 供 mall-product 在「保存商品」时维护 sku。
 *
 * <h3>为什么需要它（拆库带来的必然结果）</h3>
 * <pre>
 * 归属：pms_sku_stock → mall_order 库（决策 6：库存跟订单走）
 *       理由：下单要「扣库存 + 写订单」，同库才能用**本地事务** → 不需要 Seata
 * 冲突：但「保存商品」要维护 sku（新增/修改/删除规格）→ 商品服务读不到这张表
 * 结论：商品服务通过 Feign 请订单服务代写 → 本控制器就是那个"代写"入口
 * </pre>
 *
 * <h3>三个设计约定</h3>
 * <ol>
 *   <li><b>路径 {@code /internal/**}</b>：网关**没有**这条路由 → 外部访问一律 404，
 *       只有服务间的 Feign 调用（lb://mall-order）能到，天然不可从公网触达。</li>
 *   <li><b>不走网关 ⇒ 不经过 RBAC</b>：这是服务间内部调用，鉴权由「不能从外部访问」保证。</li>
 *   <li><b>直接返回实体（不包 {@code CommonResult}）</b>：内部契约越简单越好 ——
 *       Feign 直接反序列化成 {@code List<PmsSkuStock>}，省掉一层解包与错误码判断。
 *       异常仍会被 {@code GlobalExceptionHandler} 统一兜成业务错误体（非 200）。</li>
 * </ol>
 *
 * <h3>为什么按「CRUD 粒度」暴露（而不是"保存商品"这种业务粒度）</h3>
 * 因为 {@code PmsProductServiceImpl} 里 sku 的维护逻辑（差量更新：新增哪些、删除哪些、
 * 修改哪些）**属于商品域的业务规则**，只是存储落在订单库。所以这里只提供原子操作，
 * 业务判断仍留在商品服务 —— 代价是服务间接口偏"数据访问"风格，
 * 这是「**事务边界优先于领域纯度**」的取舍（已记入笔记）。
 */
@RestController
@RequestMapping("/internal/sku")
public class SkuInternalController {

    private final PmsSkuStockMapper skuStockMapper;

    public SkuInternalController(PmsSkuStockMapper skuStockMapper) {
        this.skuStockMapper = skuStockMapper;
    }

    /** 按商品 ID 查 sku 列表（商品详情、商品编辑回显都要用） */
    @PostMapping("/listByProductId")
    public List<PmsSkuStock> listByProductId(@RequestParam("productId") Long productId) {
        PmsSkuStockExample example = new PmsSkuStockExample();
        example.createCriteria().andProductIdEqualTo(productId);
        return skuStockMapper.selectByExample(example);
    }

    /**
     * 批量新增 sku。
     * 注：这里用「循环单条 insert」而不是 mall 原有的 {@code insertList}（多值 INSERT），
     * sku 数量通常是几个到几十个，差异可忽略；少一份自定义 XML 更简单。
     */
    @PostMapping("/batchInsert")
    public int batchInsert(@RequestBody List<PmsSkuStock> skuList) {
        if (skuList == null || skuList.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (PmsSkuStock sku : skuList) {
            count += skuStockMapper.insert(sku);
        }
        return count;
    }

    /** 批量更新 sku（按主键选择性更新，与单体 `updateByPrimaryKeySelective` 行为一致） */
    @PostMapping("/batchUpdate")
    public int batchUpdate(@RequestBody List<PmsSkuStock> skuList) {
        if (skuList == null || skuList.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (PmsSkuStock sku : skuList) {
            count += skuStockMapper.updateByPrimaryKeySelective(sku);
        }
        return count;
    }

    /** 按主键批量删除 sku */
    @PostMapping("/batchDelete")
    public int batchDelete(@RequestBody List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        PmsSkuStockExample example = new PmsSkuStockExample();
        example.createCriteria().andIdIn(ids);
        return skuStockMapper.deleteByExample(example);
    }

    /** 按商品 ID 删除其全部 sku（商品编辑时前端未传 sku 列表 → 全删） */
    @PostMapping("/deleteByProductId")
    public int deleteByProductId(@RequestParam("productId") Long productId) {
        PmsSkuStockExample example = new PmsSkuStockExample();
        example.createCriteria().andProductIdEqualTo(productId);
        return skuStockMapper.deleteByExample(example);
    }
}