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
public class SmsFlashPromotionSession implements Serializable {
    @Schema(description = "编号")
    private Long id;

    @Schema(description = "场次名称")
    private String name;

    @Schema(description = "每日开始时间")
    private Date startTime;

    @Schema(description = "每日结束时间")
    private Date endTime;

    @Schema(description = "启用状态：0->不启用；1->启用")
    private Integer status;

    @Schema(description = "创建时间")
    private Date createTime;

    private static final long serialVersionUID = 1L;
}