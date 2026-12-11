package com.macro.mall.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 分片上传初始化/合并结果
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioUploadTaskResult {

    @Schema(description = "上传任务ID")
    private String taskId;
    @Schema(description = "MinIO分片上传ID")
    private String uploadId;
    @Schema(description = "分片大小(字节)")
    private Integer chunkSize;
    @Schema(description = "总分片数")
    private Integer totalChunks;
    @Schema(description = "已上传分片索引(断点续传时仅需重传缺失分片)")
    private List<Integer> uploadedIndexes;
    @Schema(description = "文件访问URL(合并完成后才有值)")
    private String url;
    @Schema(description = "任务状态:1上传中 2已完成")
    private Integer status;
}
