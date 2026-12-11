package com.macro.mall.admin.service;

import com.macro.mall.admin.dto.MinioChunkParam;
import com.macro.mall.admin.dto.MinioInitParam;
import com.macro.mall.admin.dto.MinioUploadStatusResult;
import com.macro.mall.admin.dto.MinioUploadTaskResult;
import org.springframework.web.multipart.MultipartFile;

/**
 * MinIO分片上传Service
 * Created by macro on 2026/8/22.
 */
public interface MinioUploadService {

    /**
     * 初始化分片上传任务（幂等：同MD5文件直接复用旧任务，实现秒传/断点续传）
     */
    MinioUploadTaskResult init(MinioInitParam param);

    /**
     * 上传单个分片（校验MD5后提交上传线程池异步执行）
     */
    void uploadChunk(MinioChunkParam param, MultipartFile file);

    /**
     * 查询上传进度
     */
    MinioUploadStatusResult getStatus(String taskId);

    /**
     * 合并分片，完成上传
     */
    MinioUploadTaskResult complete(String taskId);

    /**
     * 中止上传任务
     */
    void abort(String taskId);
}
