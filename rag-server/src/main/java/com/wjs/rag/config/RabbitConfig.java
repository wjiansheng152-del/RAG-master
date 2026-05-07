package com.wjs.rag.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ：入库交换机与队列（与冻结路由键命名一致）。
 */
@Configuration
public class RabbitConfig {

    @Bean
    public Jackson2JsonMessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory cf, Jackson2JsonMessageConverter conv) {
        RabbitTemplate t = new RabbitTemplate(cf);
        t.setMessageConverter(conv);
        return t;
    }

    @Bean
    public TopicExchange ragTopicExchange(RagProperties props) {
        return new TopicExchange(props.getIngestExchange(), true, false);
    }

    @Bean
    public Queue ingestQueue(RagProperties props) {
        return new Queue(props.getIngestQueue(), true);
    }

    @Bean
    public Binding ingestBinding(Queue ingestQueue, TopicExchange ragTopicExchange, RagProperties props) {
        return BindingBuilder.bind(ingestQueue).to(ragTopicExchange).with(props.getIngestRoutingKey());
    }
}
