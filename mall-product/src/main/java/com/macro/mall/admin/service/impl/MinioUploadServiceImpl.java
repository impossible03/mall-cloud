package com.macro.mall.admin.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.infrastructure.component.MinioMultipartUploader;
import com.macro.mall.infrastructure.persistence.mybatis.UploadChunkDao;
import com.macro.mall.infrastructure.persistence.mybatis.UploadTaskDao;
import com.macro.mall.admin.dto.MinioChunkParam;
import com.macro.mall.admin.dto.MinioInitParam;
import com.macro.mall.admin.dto.MinioUploadStatusResult;
import com.macro.mall.admin.dto.MinioUploadTaskResult;
import com.macro.mall.infrastructure.persistence.model.UploadChunk;
import com.macro.mall.infrastructure.persistence.model.UploadTask;
import com.macro.mall.admin.service.MinioUploadService;
import io.minio.messages.Part;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * MinIO分片上传Service实现类
 * 核心设计：任务表+分片表落库记录上传状态，断点续传基于已上传分片索引；
 * 分片上传基于S3 Multipart协议（MinioMultipartUploader）提交独立线程池并行执行，
 * 合并前通过listParts对账保证数据一致性。
 * Created by macro on 2026/8/22.
 */
@Service
public class MinioUploadServiceImpl implements MinioUploadService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MinioUploadServiceImpl.class);

    @Value("${minio.endpoint}")
    private String ENDPOINT;
    @Value("${minio.bucketName}")
    private String BUCKET_NAME;

    private final MinioMultipartUploader minioMultipartUploader;
    private final UploadTaskDao taskDao;
    private final UploadChunkDao chunkDao;
    private final ThreadPoolTaskExecutor minioUploadExecutor;

    public MinioUploadServiceImpl(MinioMultipartUploader minioMultipartUploader,
            UploadTaskDao taskDao,
            UploadChunkDao chunkDao,
            @Qualifier("minioUploadExecutor") ThreadPoolTaskExecutor minioUploadExecutor) {
        this.minioMultipartUploader = minioMultipartUploader;
        this.taskDao = taskDao;
        this.chunkDao = chunkDao;
        this.minioUploadExecutor = minioUploadExecutor;
    }

    @Override
    public MinioUploadTaskResult init(MinioInitParam param) {
        if (StrUtil.hasBlank(param.getFileMd5(), param.getFileName()) || param.getTotalSize() == null
                || param.getChunkSize() == null || param.getChunkSize() <= 0) {
            throw new ApiException("初始化参数不完整");
        }
        // 同MD5文件已存在任务 => 直接复用，实现秒传与断点续传
        UploadTask exist = taskDao.selectByMd5(param.getFileMd5());
        if (exist != null) {
            // 用MinIO实际已上传分片对账兜底，防止分片表记录丢失
            syncChunksFromMinio(exist);
            return buildResult(exist);
        }
        String objectName = new SimpleDateFormat("yyyyMMdd").format(new Date()) + "/" + param.getFileName();
        String uploadId;
        try {
            uploadId = minioMultipartUploader.createMultipartUpload(objectName);
        } catch (Exception e) {
            LOGGER.error("初始化分片上传失败", e);
            throw new ApiException("初始化分片上传失败:" + e.getMessage());
        }
        UploadTask task = new UploadTask();
        task.setTaskId(UUID.randomUUID().toString().replace("-", ""));
        task.setFileMd5(param.getFileMd5());
        task.setFileName(param.getFileName());
        task.setTotalSize(param.getTotalSize());
        task.setChunkSize(param.getChunkSize());
        task.setTotalChunks((int) ((param.getTotalSize() + param.getChunkSize() - 1) / param.getChunkSize()));
        task.setObjectName(objectName);
        task.setUploadId(uploadId);
        task.setStatus(1);
        taskDao.insert(task);
        // 批量初始化分片占位记录（状态0），用于进度统计与断点续传查询
        int totalChunks = task.getTotalChunks();
        List<UploadChunk> chunkList = new ArrayList<>(totalChunks);
        for (int i = 1; i <= totalChunks; i++) {
            UploadChunk chunk = new UploadChunk();
            chunk.setTaskId(task.getTaskId());
            chunk.setChunkIndex(i);
            // 最后一片大小可能不满chunkSize
            chunk.setChunkSize((int) Math.min(param.getChunkSize(),
                    param.getTotalSize() - (long) (i - 1) * param.getChunkSize()));
            chunk.setStatus(0);
            chunkList.add(chunk);
        }
        chunkDao.insertBatch(chunkList);
        LOGGER.info("初始化分片上传任务成功, taskId={}, 分片数={}", task.getTaskId(), totalChunks);
        return buildResult(task);
    }

    @Override
    public void uploadChunk(MinioChunkParam param, MultipartFile file) {
        if (param.getTaskId() == null || param.getChunkIndex() == null) {
            throw new ApiException("分片参数不完整");
        }
        UploadTask task = taskDao.selectByTaskId(param.getTaskId());
        if (task == null) {
            throw new ApiException("上传任务不存在");
        }
        if (task.getStatus() != 1) {
            throw new ApiException("任务不在上传中状态");
        }
        if (param.getChunkIndex() < 1 || param.getChunkIndex() > task.getTotalChunks()) {
            throw new ApiException("分片序号非法");
        }
        // 已上传的分片直接返回，保证接口幂等（断点续传场景前端可能重复提交）
        UploadChunk existChunk = chunkDao.selectByTaskAndIndex(task.getTaskId(), param.getChunkIndex());
        if (existChunk != null && existChunk.getStatus() == 1) {
            return;
        }
        // 服务端MD5校验，防止传输过程数据损坏
        try {
            String digest = DigestUtil.md5Hex(file.getInputStream());
            if (!digest.equalsIgnoreCase(param.getChunkMd5())) {
                throw new ApiException("分片MD5校验失败");
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException("读取分片内容失败");
        }
        // 请求线程内读入内存，保证上传线程池拿到的数据可靠（分片5MB左右，并发8约40MB，可接受）
        byte[] chunkData;
        try {
            chunkData = file.getBytes();
        } catch (Exception e) {
            throw new ApiException("读取分片内容失败");
        }
        String objectName = task.getObjectName();
        String uploadId = task.getUploadId();
        int chunkIndex = param.getChunkIndex();
        // 提交上传线程池异步执行，不阻塞请求线程
        minioUploadExecutor.execute(() -> {
            try {
                String etag = minioMultipartUploader.uploadPart(objectName, uploadId, chunkIndex, chunkData);
                // 乐观更新：仅当分片仍为未上传状态时更新，防止并发重复上传互相覆盖
                chunkDao.updateUploaded(task.getTaskId(), chunkIndex, etag, param.getChunkMd5());
            } catch (Exception e) {
                LOGGER.error("分片{}上传失败, taskId={}", chunkIndex, task.getTaskId(), e);
            }
        });
    }

    @Override
    public MinioUploadStatusResult getStatus(String taskId) {
        UploadTask task = taskDao.selectByTaskId(taskId);
        if (task == null) {
            throw new ApiException("上传任务不存在");
        }
        int uploadedChunks = chunkDao.countUploaded(taskId);
        MinioUploadStatusResult result = new MinioUploadStatusResult();
        result.setTaskId(taskId);
        result.setTotalChunks(task.getTotalChunks());
        result.setUploadedChunks(uploadedChunks);
        result.setStatus(task.getStatus());
        result.setProgress(task.getTotalChunks() == 0 ? 0 : uploadedChunks * 100 / task.getTotalChunks());
        return result;
    }

    @Override
    public MinioUploadTaskResult complete(String taskId) {
        UploadTask task = taskDao.selectByTaskId(taskId);
        if (task == null) {
            throw new ApiException("上传任务不存在");
        }
        if (task.getStatus() == 2) {
            return buildResult(task);
        }
        // 合并前用MinIO侧分片对账兜底，保证分片记录与实际情况一致
        syncChunksFromMinio(task);
        int uploadedChunks = chunkDao.countUploaded(taskId);
        if (uploadedChunks < task.getTotalChunks()) {
            throw new ApiException("分片未全部上传完成, 当前" + uploadedChunks + "/" + task.getTotalChunks());
        }
        List<Part> parts = chunkDao.selectByTaskId(taskId).stream()
                .filter(c -> c.getStatus() == 1 && c.getEtag() != null)
                .sorted(Comparator.comparing(UploadChunk::getChunkIndex))
                .map(c -> new Part(c.getChunkIndex(), c.getEtag()))
                .collect(Collectors.toList());
        try {
            minioMultipartUploader.completeMultipartUpload(task.getObjectName(), task.getUploadId(), parts);
            taskDao.updateStatus(taskId, 2, null);
            task.setStatus(2);
            LOGGER.info("分片上传合并完成, taskId={}, objectName={}", taskId, task.getObjectName());
        } catch (Exception e) {
            LOGGER.error("分片合并失败, taskId={}", taskId, e);
            throw new ApiException("分片合并失败:" + e.getMessage());
        }
        return buildResult(task);
    }

    @Override
    public void abort(String taskId) {
        UploadTask task = taskDao.selectByTaskId(taskId);
        if (task == null) {
            throw new ApiException("上传任务不存在");
        }
        if (task.getStatus() == 2) {
            return;
        }
        try {
            minioMultipartUploader.abortMultipartUpload(task.getObjectName(), task.getUploadId());
        } catch (Exception e) {
            LOGGER.warn("中止分片上传失败, taskId={}", taskId, e);
        }
        chunkDao.deleteByTaskId(taskId);
        taskDao.updateStatus(taskId, 4, null);
    }

    /**
     * 用MinIO侧实际已上传分片对账同步分片表，保证断点续传数据的可靠性
     */
    private void syncChunksFromMinio(UploadTask task) {
        try {
            List<Part> parts = minioMultipartUploader.listParts(task.getObjectName(), task.getUploadId());
            for (Part part : parts) {
                UploadChunk existChunk = chunkDao.selectByTaskAndIndex(task.getTaskId(), part.partNumber());
                if (existChunk == null) {
                    UploadChunk chunk = new UploadChunk();
                    chunk.setTaskId(task.getTaskId());
                    chunk.setChunkIndex(part.partNumber());
                    chunk.setChunkSize(0);
                    chunk.setStatus(1);
                    chunk.setEtag(part.etag());
                    chunk.setChunkMd5("");
                    chunkDao.insertBatch(java.util.Collections.singletonList(chunk));
                } else if (existChunk.getStatus() == 0) {
                    chunkDao.updateUploaded(task.getTaskId(), part.partNumber(), part.etag(), "");
                }
            }
        } catch (Exception e) {
            LOGGER.warn("MinIO分片对账失败, taskId={}", task.getTaskId(), e);
        }
    }

    /**
     * 构建初始化/完成结果，返回已上传分片索引用于断点续传
     */
    private MinioUploadTaskResult buildResult(UploadTask task) {
        List<Integer> uploadedIndexes = chunkDao.selectByTaskId(task.getTaskId()).stream()
                .filter(c -> c.getStatus() == 1)
                .map(UploadChunk::getChunkIndex)
                .sorted()
                .collect(Collectors.toList());
        MinioUploadTaskResult result = new MinioUploadTaskResult();
        result.setTaskId(task.getTaskId());
        result.setUploadId(task.getUploadId());
        result.setChunkSize(task.getChunkSize());
        result.setTotalChunks(task.getTotalChunks());
        result.setUploadedIndexes(uploadedIndexes);
        result.setStatus(task.getStatus());
        if (task.getStatus() == 2) {
            result.setUrl(ENDPOINT + "/" + BUCKET_NAME + "/" + task.getObjectName());
        }
        return result;
    }
}
