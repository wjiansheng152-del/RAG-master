package com.wjs.rag.infrastructure.storage;

import com.wjs.rag.config.MinioProperties;
import java.io.IOException;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * 对象存储封装：当前对接 MinIO，后续换云 OSS 仅需替换配置与客户端 Bean。
 */
@Service
@RequiredArgsConstructor
public class S3ObjectStorageService {

    private final S3Client s3Client;
    private final MinioProperties props;

    public void put(String key, InputStream inputStream, long contentLength, String contentType) {
        PutObjectRequest req = PutObjectRequest.builder()
                .bucket(props.getBucket())
                .key(key)
                .contentType(contentType != null ? contentType : "application/octet-stream")
                .build();
        s3Client.putObject(req, RequestBody.fromInputStream(inputStream, contentLength));
    }

    public InputStream get(String key) {
        GetObjectRequest req = GetObjectRequest.builder().bucket(props.getBucket()).key(key).build();
        return s3Client.getObject(req);
    }

    /** 读取整个对象为字节数组，供解析流水线使用。 */
    public byte[] getBytes(String key) throws IOException {
        try (InputStream in = get(key)) {
            return in.readAllBytes();
        }
    }

    /** 永久删除对象（文档删除时调用；对象不存在时忽略）。 */
    public void delete(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        try {
            DeleteObjectRequest req =
                    DeleteObjectRequest.builder().bucket(props.getBucket()).key(key).build();
            s3Client.deleteObject(req);
        } catch (software.amazon.awssdk.services.s3.model.NoSuchKeyException ignored) {
            // 对象可能已被手工清理，不阻断后续 DB 状态更新
        }
    }
}
