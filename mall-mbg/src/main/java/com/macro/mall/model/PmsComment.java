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
public class PmsComment implements Serializable {
    private Long id;

    private Long productId;

    private String memberNickName;

    private String productName;

    @Schema(description = "评价星数：0->5")
    private Integer star;

    @Schema(description = "评价的ip")
    private String memberIp;

    private Date createTime;

    private Integer showStatus;

    @Schema(description = "购买时的商品属性")
    private String productAttribute;

    private Integer collectCouont;

    private Integer readCount;

    @Schema(description = "上传图片地址，以逗号隔开")
    private String pics;

    @Schema(description = "评论用户头像")
    private String memberIcon;

    private Integer replayCount;

    private String content;

    private static final long serialVersionUID = 1L;
}