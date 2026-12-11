package com.macro.mall.portal.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 生成订单时传入的参数
 * Created by macro on 2018/8/30.
 */
@Data
@EqualsAndHashCode
public class OrderParam {
    @Schema(description = "收货地址ID")
    private Long memberReceiveAddressId;
    @Schema(description = "优惠券ID")
    private Long couponId;
    @Schema(description = "使用的积分数")
    private Integer useIntegration;
    @Schema(description = "支付方式")
    private Integer payType;
    @Schema(description = "被选中的购物车商品ID")
    private List<Long> cartIds;
    @Schema(description = "下单幂等令牌：进入确认页时生成，防止重复提交")
    private String orderToken;
}
