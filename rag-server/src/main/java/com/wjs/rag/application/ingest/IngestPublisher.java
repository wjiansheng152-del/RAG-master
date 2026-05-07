package com.wjs.rag.application.ingest;

import com.wjs.rag.config.RagProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * 投递入库消息到 RabbitMQ（topic 交换机 + 路由键）。
 */
@Service
@RequiredArgsConstructor
public class IngestPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final RagProperties ragProperties;

    public void publish(IngestMessage message) {
        rabbitTemplate.convertAndSend(
                ragProperties.getIngestExchange(), ragProperties.getIngestRoutingKey(), message);
    }
}
