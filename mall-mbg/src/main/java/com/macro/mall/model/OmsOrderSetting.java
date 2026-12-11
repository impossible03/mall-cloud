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
public class OmsOrderSetting implements Serializable {
    private Long id;

    @Schema(description = "秒杀订单超时关闭时间(分)")
    private Integer flashOrderOvertime;

    @Schema(description = "正常订单超时时间(分)")
    private Integer normalOrderOvertime;

    @Schema(description = "发货后自动确认收货时间（天）")
    private Integer confirmOvertime;

    @Schema(description = "自动完成交易时间，不能申请售后（天）")
    private Integer finishOvertime;

    @Schema(description = "订单完成后自动好评时间（天）")
    private Integer commentOvertime;

    private static final long serialVersionUID = 1L;
}