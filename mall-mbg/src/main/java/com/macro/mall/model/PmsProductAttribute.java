package com.macro.mall.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PmsProductAttribute implements Serializable {
    private Long id;

    private Long productAttributeCategoryId;

    private String name;

    @Schema(description = "属性选择类型：0->唯一；1->单选；2->多选")
    private Integer selectType;

    @Schema(description = "属性录入方式：0->手工录入；1->从列表中选取")
    private Integer inputType;

    @Schema(description = "可选值列表，以逗号隔开")
    private String inputList;

    @Schema(description = "排序字段：最高的可以单独上传图片")
    private Integer sort;

    @Schema(description = "分类筛选样式：1->普通；1->颜色")
    private Integer filterType;

    @Schema(description = "检索类型；0->不需要进行检索；1->关键字检索；2->范围检索")
    private Integer searchType;

    @Schema(description = "相同属性产品是否关联；0->不关联；1->关联")
    private Integer relatedStatus;

    @Schema(description = "是否支持手动新增；0->不支持；1->支持")
    private Integer handAddStatus;

    @Schema(description = "属性的类型；0->规格；1->参数")
    private Integer type;

    private static final long serialVersionUID = 1L;
}