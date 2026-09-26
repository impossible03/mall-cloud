package com.macro.mall.dto;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

/**
 * 分片上传初始化参数
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioInitParam {

    @ApiModelProperty("文件MD5(前端计算，用于幂等/秒传)")
    private String fileMd5;
    @ApiModelProperty("原始文件名")
    private String fileName;
    @ApiModelProperty("文件总字节数")
    private Long totalSize;
    @ApiModelProperty("分片大小(字节)")
    private Integer chunkSize;
}
