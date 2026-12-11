package com.macro.mall.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 分片上传进度查询结果
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioUploadStatusResult {

    @Schema(description = "上传任务ID")
    private String taskId;
    @Schema(description = "总分片数")
    private Integer totalChunks;
    @Schema(description = "已上传分片数")
    private Integer uploadedChunks;
    @Schema(description = "任务状态:0待上传 1上传中 2已完成 3失败 4已中止")
    private Integer status;
    @Schema(description = "上传进度(0-100)")
    private Integer progress;
}
