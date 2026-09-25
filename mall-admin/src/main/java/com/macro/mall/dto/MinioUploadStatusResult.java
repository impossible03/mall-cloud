package com.macro.mall.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

/**
 * 分片上传进度查询结果
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioUploadStatusResult {

    @ApiModelProperty("上传任务ID")
    private String taskId;
    @ApiModelProperty("总分片数")
    private Integer totalChunks;
    @ApiModelProperty("已上传分片数")
    private Integer uploadedChunks;
    @ApiModelProperty("任务状态:0待上传 1上传中 2已完成 3失败 4已中止")
    private Integer status;
    @ApiModelProperty("上传进度(0-100)")
    private Integer progress;
}
