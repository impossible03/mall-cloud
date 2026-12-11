package com.macro.mall.infrastructure.persistence.mybatis;

import com.macro.mall.infrastructure.persistence.model.UploadChunk;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 文件上传分片自定义Dao
 * Created by macro on 2026/8/22.
 */
public interface UploadChunkDao {

    /**
     * 批量插入分片占位记录
     */
    int insertBatch(@Param("list") List<UploadChunk> chunkList);

    /**
     * 按任务ID查询全部分片
     */
    List<UploadChunk> selectByTaskId(@Param("taskId") String taskId);

    /**
     * 按任务ID和分片序号查询
     */
    UploadChunk selectByTaskAndIndex(@Param("taskId") String taskId, @Param("chunkIndex") Integer chunkIndex);

    /**
     * 统计已上传分片数
     */
    int countUploaded(@Param("taskId") String taskId);

    /**
     * 乐观更新分片为已上传（仅 status=0 时生效，防止并发重复上传覆盖）
     */
    int updateUploaded(@Param("taskId") String taskId, @Param("chunkIndex") Integer chunkIndex,
                       @Param("etag") String etag, @Param("chunkMd5") String chunkMd5);

    /**
     * 删除任务的全部分片记录
     */
    int deleteByTaskId(@Param("taskId") String taskId);
}
