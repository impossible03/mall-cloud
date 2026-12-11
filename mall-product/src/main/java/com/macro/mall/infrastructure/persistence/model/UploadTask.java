package com.macro.mall.infrastructure.persistence.model;

import lombok.Data;

import java.util.Date;

/**
 * 文件上传任务
 * Created by macro on 2026/8/22.
 */
@Data
public class UploadTask {
    /**
     * 主键
     */
    private Long id;
    /**
     * 上传任务ID(唯一)
     */
    private String taskId;
    /**
     * 文件MD5，用于幂等/秒传
     */
    private String fileMd5;
    /**
     * 原始文件名
     */
    private String fileName;
    /**
     * 文件总字节数
     */
    private Long totalSize;
    /**
     * 分片大小(字节)
     */
    private Integer chunkSize;
    /**
     * 总分片数
     */
    private Integer totalChunks;
    /**
     * MinIO对象名
     */
    private String objectName;
    /**
     * MinIO分片上传ID
     */
    private String uploadId;
    /**
     * 0待上传 1上传中 2已完成 3失败 4已中止
     */
    private Integer status;
    /**
     * 失败原因
     */
    private String errorMsg;
    /**
     * 创建时间
     */
    private Date createTime;
    /**
     * 更新时间
     */
    private Date updateTime;
}
