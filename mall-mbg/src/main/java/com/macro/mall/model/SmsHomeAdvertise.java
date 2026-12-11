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
public class SmsHomeAdvertise implements Serializable {
    private Long id;

    private String name;

    @Schema(description = "轮播位置：0->PC首页轮播；1->app首页轮播")
    private Integer type;

    private String pic;

    private Date startTime;

    private Date endTime;

    @Schema(description = "上下线状态：0->下线；1->上线")
    private Integer status;

    @Schema(description = "点击数")
    private Integer clickCount;

    @Schema(description = "下单数")
    private Integer orderCount;

    @Schema(description = "链接地址")
    private String url;

    @Schema(description = "备注")
    private String note;

    @Schema(description = "排序")
    private Integer sort;

    private static final long serialVersionUID = 1L;
}