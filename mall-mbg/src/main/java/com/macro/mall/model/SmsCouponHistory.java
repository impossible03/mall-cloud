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
public class SmsCouponHistory implements Serializable {
    private Long id;

    private Long couponId;

    private Long memberId;

    private String couponCode;

    @Schema(description = "领取人昵称")
    private String memberNickname;

    @Schema(description = "获取类型：0->后台赠送；1->主动获取")
    private Integer getType;

    private Date createTime;

    @Schema(description = "使用状态：0->未使用；1->已使用；2->已过期")
    private Integer useStatus;

    @Schema(description = "使用时间")
    private Date useTime;

    @Schema(description = "订单编号")
    private Long orderId;

    @Schema(description = "订单号码")
    private String orderSn;

    private static final long serialVersionUID = 1L;
}