package com.wjs.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MinIO（S3 兼容）连接配置；后续换云 OSS 时仅调整 endpoint 与凭证即可。
 */
@Data
@ConfigurationProperties(prefix = "app.minio")
public class MinioProperties {

    /** 服务端点，例如 http://127.0.0.1:9000 */
    private String endpoint;

    private String accessKey;

    private String secretKey;

    /** 默认桶名 */
    private String bucket;
}
