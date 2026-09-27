package com.macro.mall.controller;

import com.macro.mall.mapper.PmsBrandMapper;
import com.macro.mall.mapper.PmsProductAttributeMapper;
import com.macro.mall.mapper.PmsProductFullReductionMapper;
import com.macro.mall.mapper.PmsProductLadderMapper;
import com.macro.mall.mapper.PmsProductMapper;
import com.macro.mall.model.PmsBrand;
import com.macro.mall.model.PmsBrandExample;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductAttributeExample;
import com.macro.mall.model.PmsProductExample;
import com.macro.mall.model.PmsProductFullReduction;
import com.macro.mall.model.PmsProductFullReductionExample;
import com.macro.mall.model.PmsProductLadder;
import com.macro.mall.model.PmsProductLadderExample;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;

/**
 * 商品域内部接口（仅供服务间 Feign 调用，不对外暴露）。
 *
 * <p>为什么需要它：拆库后商品相关的表都在本服务（mall_product 库），
 * 订单服务（mall-order）的购物车、促销算价、会员收藏/浏览/关注等场景需要读这些数据，
 * 但跨库 JOIN 已经不可能 —— 于是把「按 id 批量取」的原语暴露成本服务的内部接口，
 * 由调用方在 Java 里自行组装。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>路径统一放 {@code /internal/**}：网关没有配置该前缀的路由，外部访问直接 404。</li>
 *   <li>返回**裸实体**（mall-mbg 的 model），不包 {@code CommonResult}：
 *       两个服务共用同一份 mall-mbg，model 天然是共同的「传输契约」，
 *       包一层壳反而要求调用方先拆壳再判 code，徒增样板代码。</li>
 *   <li>按 **CRUD 粒度**而非「业务语义粒度」暴露（如 listLadderByProductIds 而不是
 *       getCartProduct）：业务语义的组装逻辑留在调用方，接口才能被多个场景复用，
 *       也不会把调用方的领域模型（CartProduct / PromotionProduct）泄漏到本服务。</li>
 * </ul>
 */
@RestController
@RequestMapping("/internal/product")
@Tag(name = "ProductInternalController", description = "商品域内部接口")
public class ProductInternalController {
    @Autowired
    private PmsProductMapper productMapper;
    @Autowired
    private PmsProductAttributeMapper productAttributeMapper;
    @Autowired
    private PmsProductLadderMapper productLadderMapper;
    @Autowired
    private PmsProductFullReductionMapper productFullReductionMapper;
    @Autowired
    private PmsBrandMapper brandMapper;

    /**
     * 按 id 批量取商品（不过滤上下架/删除状态，由调用方自行判断，保持与单体 SQL 一致的语义）
     */
    @PostMapping("/listByIds")
    public List<PmsProduct> listByIds(@RequestBody List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        PmsProductExample example = new PmsProductExample();
        example.createCriteria().andIdIn(ids);
        return productMapper.selectByExample(example);
    }

    /**
     * 按「商品属性分类 id」批量取规格属性（type=0 即规格，按 sort 倒序）
     * <p>对应单体 SQL：{@code LEFT JOIN pms_product_attribute ON ... WHERE pa.type = 0 ORDER BY pa.sort desc}
     */
    @PostMapping("/listAttributeByCategoryIds")
    public List<PmsProductAttribute> listAttributeByCategoryIds(@RequestBody List<Long> categoryIds) {
        if (CollectionUtils.isEmpty(categoryIds)) {
            return Collections.emptyList();
        }
        PmsProductAttributeExample example = new PmsProductAttributeExample();
        example.createCriteria()
                .andProductAttributeCategoryIdIn(categoryIds)
                .andTypeEqualTo(0);
        example.setOrderByClause("sort desc");
        return productAttributeMapper.selectByExample(example);
    }

    /**
     * 按商品 id 批量取阶梯（打折）促销配置
     */
    @PostMapping("/listLadderByProductIds")
    public List<PmsProductLadder> listLadderByProductIds(@RequestBody List<Long> productIds) {
        if (CollectionUtils.isEmpty(productIds)) {
            return Collections.emptyList();
        }
        PmsProductLadderExample example = new PmsProductLadderExample();
        example.createCriteria().andProductIdIn(productIds);
        return productLadderMapper.selectByExample(example);
    }

    /**
     * 按商品 id 批量取满减促销配置
     */
    @PostMapping("/listFullReductionByProductIds")
    public List<PmsProductFullReduction> listFullReductionByProductIds(@RequestBody List<Long> productIds) {
        if (CollectionUtils.isEmpty(productIds)) {
            return Collections.emptyList();
        }
        PmsProductFullReductionExample example = new PmsProductFullReductionExample();
        example.createCriteria().andProductIdIn(productIds);
        return productFullReductionMapper.selectByExample(example);
    }

    /**
     * 按 id 批量取品牌
     */
    @PostMapping("/brandListByIds")
    public List<PmsBrand> brandListByIds(@RequestBody List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        PmsBrandExample example = new PmsBrandExample();
        example.createCriteria().andIdIn(ids);
        return brandMapper.selectByExample(example);
    }
}
