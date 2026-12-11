package com.macro.mall.infrastructure.persistence.model;

import lombok.Data;

import java.util.Date;

/**
 * 文件上传分片
 * Created by macro on 2026/8/22.
 */
@Data
public class UploadChunk {
    /**
     * 主键
     */
    private Long id;
    /**
     * 所属任务ID
     */
    private String taskId;
    /**
     * 分片序号(从1开始)
     */
    private Integer chunkIndex;
    /**
     * 分片MD5(上传时校验通过后写入)
     */
    private String chunkMd5;
    /**
     * 分片大小(字节)
     */
    private Integer chunkSize;
    /**
     * 0未上传 1已上传
     */
    private Integer status;
    /**
     * MinIO返回的ETag，合并时使用
     */
    private String etag;
    /**
     * 上传时间
     */
    private Date uploadTime;
}
