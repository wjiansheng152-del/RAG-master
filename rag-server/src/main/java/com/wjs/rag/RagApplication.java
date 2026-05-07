package com.wjs.rag;

import com.wjs.rag.config.JwtProperties;
import com.wjs.rag.config.MinioProperties;
import com.wjs.rag.config.RagProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * RAG 服务入口：脚手架 + 最小闭环（上传 → 索引 → 检索 → 回答）。
 */
@SpringBootApplication
@EnableConfigurationProperties({MinioProperties.class, JwtProperties.class, RagProperties.class})
@org.springframework.amqp.rabbit.annotation.EnableRabbit
public class RagApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagApplication.class, args);
    }
}
