package com.wjs.rag.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

/**
 * 启动时确保 MinIO 桶存在（开发友好；生产可由运维预创建）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class S3BucketInitializer {

    private final S3Client s3Client;
    private final MinioProperties minioProperties;

    @EventListener(ApplicationReadyEvent.class)
    public void ensureBucket() {
        String bucket = minioProperties.getBucket();
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            log.info("S3 桶已存在: {}", bucket);
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("已创建 S3 桶: {}", bucket);
        } catch (S3Exception e) {
            log.warn("检查/创建桶失败（可稍后重试）: {}", e.awsErrorDetails().errorMessage());
        }
    }
}
