package com.macro.mall.controller;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.dto.BucketPolicyConfigDto;
import com.macro.mall.dto.MinioChunkParam;
import com.macro.mall.dto.MinioInitParam;
import com.macro.mall.dto.MinioUploadDto;
import com.macro.mall.service.MinioUploadService;
import io.minio.*;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * MinIO对象存储管理Controller
 * Created by macro on 2019/12/25.
 */
@Api(tags = "MinioController")
@Tag(name = "MinioController", description = "MinIO对象存储管理")
@RequestMapping("/minio")
@RestController
public class MinioController {

    private static final Logger LOGGER = LoggerFactory.getLogger(MinioController.class);
    @Value("${minio.endpoint}")
    private String ENDPOINT;
    @Value("${minio.bucketName}")
    private String BUCKET_NAME;

    @Autowired
    private MinioClient minioClient;
    @Autowired
    private MinioUploadService minioUploadService;

    @ApiOperation("初始化分片上传任务")
    @RequestMapping(value = "/upload/init", method = RequestMethod.POST)
    public CommonResult initUpload(@RequestBody MinioInitParam param) {
        return CommonResult.success(minioUploadService.init(param));
    }

    @ApiOperation("上传文件分片")
    @RequestMapping(value = "/upload/chunk", method = RequestMethod.POST)
    public CommonResult uploadChunk(MinioChunkParam param, @RequestPart("file") MultipartFile file) {
        minioUploadService.uploadChunk(param, file);
        return CommonResult.success(null);
    }

    @ApiOperation("查询上传进度")
    @RequestMapping(value = "/upload/status", method = RequestMethod.GET)
    public CommonResult uploadStatus(@RequestParam("taskId") String taskId) {
        return CommonResult.success(minioUploadService.getStatus(taskId));
    }

    @ApiOperation("合并分片完成上传")
    @RequestMapping(value = "/upload/complete", method = RequestMethod.POST)
    public CommonResult completeUpload(@RequestParam("taskId") String taskId) {
        return CommonResult.success(minioUploadService.complete(taskId));
    }

    @ApiOperation("中止上传任务")
    @RequestMapping(value = "/upload/abort", method = RequestMethod.POST)
    public CommonResult abortUpload(@RequestParam("taskId") String taskId) {
        minioUploadService.abort(taskId);
        return CommonResult.success(null);
    }

    @ApiOperation("文件上传(单文件全量上传，兼容原接口)")
    @RequestMapping(value = "/upload", method = RequestMethod.POST)
    public CommonResult upload(@RequestPart("file") MultipartFile file) {
        try {
            // 复用Spring容器中的MinioClient单例Bean
            boolean isExist = minioClient.bucketExists(BucketExistsArgs.builder().bucket(BUCKET_NAME).build());
            if (isExist) {
                LOGGER.info("存储桶已经存在！");
            } else {
                // 创建存储桶并设置只读权限
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(BUCKET_NAME).build());
                BucketPolicyConfigDto bucketPolicyConfigDto = createBucketPolicyConfigDto(BUCKET_NAME);
                SetBucketPolicyArgs setBucketPolicyArgs = SetBucketPolicyArgs.builder().bucket(BUCKET_NAME).config(JSONUtil.toJsonStr(bucketPolicyConfigDto)).build();
                minioClient.setBucketPolicy(setBucketPolicyArgs);
            }
            String filename = file.getOriginalFilename();
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
            // 设置存储对象名称
            String objectName = sdf.format(new Date()) + "/" + filename;
            // 使用putObject上传一个文件到存储桶中
            PutObjectArgs putObjectArgs = PutObjectArgs.builder().bucket(BUCKET_NAME).object(objectName).contentType(file.getContentType()).stream(file.getInputStream(), file.getSize(), ObjectWriteArgs.MIN_MULTIPART_SIZE).build();
            minioClient.putObject(putObjectArgs);
            LOGGER.info("文件上传成功!");
            MinioUploadDto minioUploadDto = new MinioUploadDto();
            minioUploadDto.setName(filename);
            minioUploadDto.setUrl(ENDPOINT + "/" + BUCKET_NAME + "/" + objectName);
            return CommonResult.success(minioUploadDto);
        } catch (Exception e) {
            e.printStackTrace();
            LOGGER.info("上传发生错误: {}！", e.getMessage());
        }
        return CommonResult.failed();
    }

    /**
     * 创建存储桶的访问策略，设置为只读权限
     */
    private BucketPolicyConfigDto createBucketPolicyConfigDto(String bucketName) {
        BucketPolicyConfigDto.Statement statement = BucketPolicyConfigDto.Statement.builder().Effect("Allow").Principal("*").Action("s3:GetObject").Resource("arn:aws:s3:::" + bucketName + "/*.**").build();
        return BucketPolicyConfigDto.builder().Version("2012-10-17").Statement(CollUtil.toList(statement)).build();
    }

    @ApiOperation("文件删除")
    @RequestMapping(value = "/delete", method = RequestMethod.POST)
    public CommonResult delete(@RequestParam("objectName") String objectName) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(BUCKET_NAME).object(objectName).build());
            return CommonResult.success(null);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return CommonResult.failed();
    }
}
