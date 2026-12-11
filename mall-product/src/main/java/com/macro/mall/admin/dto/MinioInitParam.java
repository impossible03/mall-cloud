package com.macro.mall.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 分片上传初始化参数
 * Created by macro on 2026/8/22.
 */
@Data
public class MinioInitParam {

    @Schema(description = "文件MD5(前端计算，用于幂等/秒传)")
    private String fileMd5;
    @Schema(description = "原始文件名")
    private String fileName;
    @Schema(description = "文件总字节数")
    private Long totalSize;
    @Schema(description = "分片大小(字节)")
    private Integer chunkSize;
}
