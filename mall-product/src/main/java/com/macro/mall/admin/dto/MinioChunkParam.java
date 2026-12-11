package com.macro.mall.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 分片上传参数（与MultipartFile配合使用）
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioChunkParam {

    @Schema(description = "上传任务ID")
    private String taskId;
    @Schema(description = "分片序号(从1开始)")
    private Integer chunkIndex;
    @Schema(description = "分片MD5(服务端校验用)")
    private String chunkMd5;
}
