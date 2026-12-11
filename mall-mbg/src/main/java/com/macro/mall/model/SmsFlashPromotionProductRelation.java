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
public class SmsFlashPromotionProductRelation implements Serializable {
    @Schema(description = "编号")
    private Long id;

    private Long flashPromotionId;

    @Schema(description = "编号")
    private Long flashPromotionSessionId;

    private Long productId;

    @Schema(description = "限时购价格")
    private BigDecimal flashPromotionPrice;

    @Schema(description = "限时购数量")
    private Integer flashPromotionCount;

    @Schema(description = "每人限购数量")
    private Integer flashPromotionLimit;

    @Schema(description = "排序")
    private Integer sort;

    private static final long serialVersionUID = 1L;
}