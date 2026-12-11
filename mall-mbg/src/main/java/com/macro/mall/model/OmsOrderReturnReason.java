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
public class OmsOrderReturnReason implements Serializable {
    private Long id;

    @Schema(description = "退货类型")
    private String name;

    private Integer sort;

    @Schema(description = "状态：0->不启用；1->启用")
    private Integer status;

    @Schema(description = "添加时间")
    private Date createTime;

    private static final long serialVersionUID = 1L;
}