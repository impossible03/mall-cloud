package com.macro.mall.infrastructure.persistence.mybatis;

import com.macro.mall.infrastructure.persistence.model.UploadTask;
import org.apache.ibatis.annotations.Param;

/**
 * 文件上传任务自定义Dao
 * Created by macro on 2026/8/22.
 */
public interface UploadTaskDao {

    /**
     * 插入上传任务
     */
    int insert(UploadTask task);

    /**
     * 按任务ID查询
     */
    UploadTask selectByTaskId(@Param("taskId") String taskId);

    /**
     * 按文件MD5查询（幂等/秒传）
     */
    UploadTask selectByMd5(@Param("fileMd5") String fileMd5);

    /**
     * 更新任务状态
     */
    int updateStatus(@Param("taskId") String taskId, @Param("status") Integer status,
                     @Param("errorMsg") String errorMsg);
}
