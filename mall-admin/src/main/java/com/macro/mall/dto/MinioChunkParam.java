package com.macro.mall.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

/**
 * 分片上传参数（与MultipartFile配合使用）
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioChunkParam {

    @ApiModelProperty("上传任务ID")
    private String taskId;
    @ApiModelProperty("分片序号(从1开始)")
    private Integer chunkIndex;
    @ApiModelProperty("分片MD5(服务端校验用)")
    private String chunkMd5;
}
