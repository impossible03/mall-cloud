package com.macro.mall.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PmsFeightTemplate implements Serializable {
    private Long id;

    private String name;

    @Schema(description = "计费类型:0->按重量；1->按件数")
    private Integer chargeType;

    @Schema(description = "首重kg")
    private BigDecimal firstWeight;

    @Schema(description = "首费（元）")
    private BigDecimal firstFee;

    private BigDecimal continueWeight;

    private BigDecimal continmeFee;

    @Schema(description = "目的地（省、市）")
    private String dest;

    private static final long serialVersionUID = 1L;
}