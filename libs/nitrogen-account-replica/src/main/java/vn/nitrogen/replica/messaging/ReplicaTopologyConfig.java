package vn.nitrogen.replica.messaging;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.nitrogen.platform.messaging.MessagingTopology;

/**
 * Queue nhận event tài khoản của service đang chạy. Khai báo ở mọi chế độ chạy, để event không bị
 * trả về learner chỉ vì worker chưa từng khởi động.
 *
 * <p>Message bị reject vào retry queue riêng, chờ 30 giây rồi quay lại đúng queue này. Không dùng
 * retry exchange chung: nó phát lại vào event exchange, nên mỗi lần một service lỗi thì mọi service
 * đều nhận thêm một bản, và số bản nhân lên khi nhiều service cùng lỗi.
 */
@Configuration
class ReplicaTopologyConfig {

    static final String USER_PROVISIONED = "core.user.provisioned";
    static final String USER_STATUS_CHANGED = "core.user.status-changed";

    private static final int RETRY_DELAY_MILLIS = 30_000;

    static String consumerName(String service) {
        return service + ".known-users";
    }

    static String queueName(String service) {
        return consumerName(service) + ".v1";
    }

    static String retryQueueName(String service) {
        return consumerName(service) + ".retry.v1";
    }

    @Bean
    Declarables replicaTopology(@Value("${nitrogen.service.name}") String service) {
        TopicExchange events = new TopicExchange(MessagingTopology.EVENT_EXCHANGE);
        Queue queue = QueueBuilder.durable(queueName(service))
                .quorum()
                .deadLetterExchange("")
                .deadLetterRoutingKey(retryQueueName(service))
                .build();
        Queue retryQueue = QueueBuilder.durable(retryQueueName(service))
                .quorum()
                .ttl(RETRY_DELAY_MILLIS)
                .deadLetterExchange("")
                .deadLetterRoutingKey(queueName(service))
                .build();
        return new Declarables(
                queue,
                retryQueue,
                BindingBuilder.bind(queue).to(events).with(USER_PROVISIONED),
                BindingBuilder.bind(queue).to(events).with(USER_STATUS_CHANGED));
    }
}
