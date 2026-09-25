package com.macro.mall.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.util.List;

/**
 * 分片上传初始化/合并结果
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioUploadTaskResult {

    @ApiModelProperty("上传任务ID")
    private String taskId;
    @ApiModelProperty("MinIO分片上传ID")
    private String uploadId;
    @ApiModelProperty("分片大小(字节)")
    private Integer chunkSize;
    @ApiModelProperty("总分片数")
    private Integer totalChunks;
    @ApiModelProperty("已上传分片索引(断点续传时仅需重传缺失分片)")
    private List<Integer> uploadedIndexes;
    @ApiModelProperty("文件访问URL(合并完成后才有值)")
    private String url;
    @ApiModelProperty("任务状态:1上传中 2已完成")
    private Integer status;
}
