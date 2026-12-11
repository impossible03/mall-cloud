package com.macro.mall.infrastructure.component;

import cn.hutool.core.util.XmlUtil;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.http.Method;
import io.minio.messages.Part;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S3 Multipart分片上传协议客户端
 * 基于AWS S3分片上传协议直接调用MinIO的HTTP接口（预签名URL + OkHttp）：
 * POST  ?uploads          创建分片上传，返回uploadId
 * PUT   ?partNumber=N     上传分片，返回ETag
 * GET   ?uploadId=xxx     列出已上传分片
 * POST  ?uploadId=xxx     合并分片
 * DELETE?uploadId=xxx     中止上传
 * 采用预签名URL方式，签名逻辑完全复用MinIO SDK，避免自行实现SigV4签名。
 * Created by macro on 2026/8/22.
 */
@Component
public class MinioMultipartUploader {

    private static final MediaType XML_MEDIA_TYPE = MediaType.parse("application/xml; charset=utf-8");
    private static final int PRESIGNED_EXPIRY_SECONDS = 7 * 24 * 3600;

    private final MinioClient minioClient;
    private final OkHttpClient httpClient;
    private final String bucketName;

    public MinioMultipartUploader(MinioClient minioClient,
                                  @Value("${minio.bucketName}") String bucketName) {
        this.minioClient = minioClient;
        this.bucketName = bucketName;
        this.httpClient = new OkHttpClient();
    }

    /**
     * 创建分片上传任务，返回MinIO侧uploadId
     */
    public String createMultipartUpload(String objectName) throws Exception {
        String url = presignedUrl(Method.POST, objectName, singleParam("uploads", ""));
        try (Response response = httpClient.newCall(new Request.Builder()
                .url(url)
                .post(RequestBody.create(null, new byte[0]))
                .build()).execute()) {
            checkResponse(response, "创建分片上传");
            return readXmlElement(response.body().string(), "UploadId");
        }
    }

    /**
     * 上传单个分片，返回该分片在MinIO上的ETag（已去除引号）
     */
    public String uploadPart(String objectName, String uploadId, int partNumber, byte[] data) throws Exception {
        Map<String, String> params = new HashMap<>();
        params.put("partNumber", String.valueOf(partNumber));
        params.put("uploadId", uploadId);
        String url = presignedUrl(Method.PUT, objectName, params);
        try (Response response = httpClient.newCall(new Request.Builder()
                .url(url)
                .put(RequestBody.create(null, data))
                .build()).execute()) {
            checkResponse(response, "上传分片" + partNumber);
            String etag = response.header("ETag");
            return etag == null ? "" : etag.replace("\"", "");
        }
    }

    /**
     * 列出该任务已上传的分片（用于断点续传对账）
     */
    public List<Part> listParts(String objectName, String uploadId) throws Exception {
        String url = presignedUrl(Method.GET, objectName, singleParam("uploadId", uploadId));
        try (Response response = httpClient.newCall(new Request.Builder()
                .url(url)
                .get()
                .build()).execute()) {
            checkResponse(response, "查询分片列表");
            Document document = XmlUtil.parseXml(response.body().string());
            NodeList partNodes = document.getElementsByTagNameNS("*", "Part");
            List<Part> parts = new ArrayList<>();
            for (int i = 0; i < partNodes.getLength(); i++) {
                Element partElement = (Element) partNodes.item(i);
                int partNumber = Integer.parseInt(readChildText(partElement, "PartNumber"));
                String etag = readChildText(partElement, "ETag");
                parts.add(new Part(partNumber, etag));
            }
            return parts;
        }
    }

    /**
     * 合并分片，完成上传
     */
    public void completeMultipartUpload(String objectName, String uploadId, List<Part> parts) throws Exception {
        String url = presignedUrl(Method.POST, objectName, singleParam("uploadId", uploadId));
        StringBuilder xml = new StringBuilder("<CompleteMultipartUpload>");
        for (Part part : parts) {
            xml.append("<Part><PartNumber>").append(part.partNumber())
                    .append("</PartNumber><ETag>").append(part.etag())
                    .append("</ETag></Part>");
        }
        xml.append("</CompleteMultipartUpload>");
        try (Response response = httpClient.newCall(new Request.Builder()
                .url(url)
                .post(RequestBody.create(XML_MEDIA_TYPE, xml.toString()))
                .build()).execute()) {
            checkResponse(response, "合并分片");
        }
    }

    /**
     * 中止分片上传
     */
    public void abortMultipartUpload(String objectName, String uploadId) throws Exception {
        String url = presignedUrl(Method.DELETE, objectName, singleParam("uploadId", uploadId));
        try (Response response = httpClient.newCall(new Request.Builder()
                .url(url)
                .delete()
                .build()).execute()) {
            checkResponse(response, "中止分片上传");
        }
    }

    /**
     * 生成预签名URL（query参数会参与签名，body不参与签名）
     */
    private String presignedUrl(Method method, String objectName, Map<String, String> queryParams) throws Exception {
        return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                .method(method)
                .bucket(bucketName)
                .object(objectName)
                .expiry(PRESIGNED_EXPIRY_SECONDS)
                .extraQueryParams(queryParams)
                .build());
    }

    private Map<String, String> singleParam(String key, String value) {
        Map<String, String> params = new HashMap<>(2);
        params.put(key, value);
        return params;
    }

    private void checkResponse(Response response, String action) throws IOException {
        if (!response.isSuccessful()) {
            throw new IOException(action + "失败, HTTP状态码:" + response.code()
                    + ", 响应:" + (response.body() == null ? "" : response.body().string()));
        }
    }

    /**
     * 读取XML指定元素文本（兼容带命名空间的响应，如S3的xmlns）
     */
    private String readXmlElement(String xml, String elementName) {
        Document document = XmlUtil.parseXml(xml);
        return document.getElementsByTagNameNS("*", elementName).item(0).getTextContent();
    }

    private String readChildText(Element element, String childName) {
        NodeList nodes = element.getElementsByTagNameNS("*", childName);
        return nodes.item(0).getTextContent();
    }
}
