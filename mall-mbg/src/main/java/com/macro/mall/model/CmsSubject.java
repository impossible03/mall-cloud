package com.macro.mall.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.util.Date;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CmsSubject implements Serializable {
    private Long id;

    private Long categoryId;

    private String title;

    @Schema(description = "专题主图")
    private String pic;

    @Schema(description = "关联产品数量")
    private Integer productCount;

    private Integer recommendStatus;

    private Date createTime;

    private Integer collectCount;

    private Integer readCount;

    private Integer commentCount;

    @Schema(description = "画册图片用逗号分割")
    private String albumPics;

    private String description;

    @Schema(description = "显示状态：0->不显示；1->显示")
    private Integer showStatus;

    @Schema(description = "转发数")
    private Integer forwardCount;

    @Schema(description = "专题分类名称")
    private String categoryName;

    private String content;

    private static final long serialVersionUID = 1L;
}