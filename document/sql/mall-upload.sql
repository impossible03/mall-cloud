-- =====================================================================
-- 文件分片上传任务表
-- =====================================================================
CREATE TABLE IF NOT EXISTS `t_file_upload_task` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `task_id`      VARCHAR(32)  NOT NULL COMMENT '上传任务ID(唯一)',
  `file_md5`     VARCHAR(64)  NOT NULL COMMENT '文件MD5，用于幂等/秒传',
  `file_name`    VARCHAR(255) NOT NULL COMMENT '原始文件名',
  `total_size`   BIGINT       NOT NULL COMMENT '文件总字节数',
  `chunk_size`   INT          NOT NULL COMMENT '分片大小(字节)',
  `total_chunks` INT          NOT NULL COMMENT '总分片数',
  `object_name`  VARCHAR(255) NOT NULL COMMENT 'MinIO对象名',
  `upload_id`    VARCHAR(128) NOT NULL COMMENT 'MinIO分片上传ID',
  `status`       TINYINT      NOT NULL DEFAULT 0 COMMENT '0待上传 1上传中 2已完成 3失败 4已中止',
  `error_msg`    VARCHAR(500) DEFAULT NULL COMMENT '失败原因',
  `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_id` (`task_id`),
  UNIQUE KEY `uk_file_md5` (`file_md5`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件上传任务表';

-- =====================================================================
-- 文件上传分片表
-- =====================================================================
CREATE TABLE IF NOT EXISTS `t_file_upload_chunk` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `task_id`     VARCHAR(32)  NOT NULL COMMENT '所属任务ID',
  `chunk_index` INT          NOT NULL COMMENT '分片序号(从1开始)',
  `chunk_md5`   VARCHAR(64)  DEFAULT NULL COMMENT '分片MD5(上传时校验通过后写入)',
  `chunk_size`  INT          NOT NULL COMMENT '分片大小(字节)',
  `status`      TINYINT      NOT NULL DEFAULT 0 COMMENT '0未上传 1已上传',
  `etag`        VARCHAR(128) DEFAULT NULL COMMENT 'MinIO返回的ETag，合并时使用',
  `upload_time` DATETIME     DEFAULT NULL COMMENT '上传时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_chunk` (`task_id`, `chunk_index`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件上传分片表';
