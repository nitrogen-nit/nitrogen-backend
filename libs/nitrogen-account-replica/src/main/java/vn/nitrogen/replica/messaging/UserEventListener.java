package vn.nitrogen.replica.messaging;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListenerConfigurer;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistrar;
import org.springframework.amqp.rabbit.listener.api.ChannelAwareMessageListener;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import vn.nitrogen.platform.messaging.InvalidMessageEnvelopeException;
import vn.nitrogen.platform.messaging.MessageEnvelope;
import vn.nitrogen.platform.messaging.MessagingTopology;
import vn.nitrogen.platform.messaging.RabbitIdempotentConsumer;
import vn.nitrogen.replica.service.KnownUserService;

/**
 * Cập nhật bản sao từ event tài khoản, cùng transaction với {@code processed_messages}.
 *
 * <p>Message sai contract vào thẳng DLQ. Lỗi khác được thử lại tối đa {@link #MAX_RETRIES} lần,
 * cách nhau 30 giây, rồi mới vào DLQ.
 *
 * <p>Đăng ký thẳng listener thay vì dùng {@code @RabbitListener}: annotation luôn đổi JSON trước
 * khi gọi method, nên message không đọc được sẽ bị reject bên ngoài lớp này và quay vòng vô hạn
 * qua retry queue.
 */
@Component
@Profile("worker")
class UserEventListener implements ChannelAwareMessageListener, RabbitListenerConfigurer {

    static final int MAX_RETRIES = 5;
    static final String FAILED_CONSUMER_HEADER = "x-nitrogen-failed-consumer";
    private static final Logger log = LoggerFactory.getLogger(UserEventListener.class);

    private final RabbitIdempotentConsumer consumer;
    private final KnownUserService users;
    private final MessageConverter converter;
    private final RabbitTemplate rabbit;
    private final String consumerName;
    private final String queue;

    UserEventListener(
            RabbitIdempotentConsumer consumer,
            KnownUserService users,
            MessageConverter converter,
            RabbitTemplate rabbit,
            @Value("${nitrogen.service.name}") String service) {
        this.consumer = consumer;
        this.users = users;
        this.converter = converter;
        this.rabbit = rabbit;
        this.consumerName = ReplicaTopologyConfig.consumerName(service);
        this.queue = ReplicaTopologyConfig.queueName(service);
    }

    @Override
    public void configureRabbitListeners(RabbitListenerEndpointRegistrar registrar) {
        var endpoint = new SimpleRabbitListenerEndpoint();
        endpoint.setId(consumerName);
        endpoint.setQueueNames(queue);
        endpoint.setAckMode(AcknowledgeMode.MANUAL);
        endpoint.setMessageListener(this);
        registrar.registerEndpoint(endpoint);
    }

    @Override
    public void onMessage(Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        try {
            consumer.processAndAcknowledge(consumerName, read(message), channel, deliveryTag,
                    envelope -> users.apply(UserEventParser.parse(envelope)));
        } catch (InvalidMessageEnvelopeException | MessageConversionException ex) {
            deadLetter(message, channel, deliveryTag, ex);
        } catch (Exception ex) {
            if (retries(message) >= MAX_RETRIES) {
                deadLetter(message, channel, deliveryTag, ex);
            } else {
                log.warn("User event failed and will be retried", ex);
                channel.basicReject(deliveryTag, false);
            }
        }
    }

    private MessageEnvelope read(Message message) {
        if (converter.fromMessage(message) instanceof MessageEnvelope envelope) {
            return envelope;
        }
        throw new InvalidMessageEnvelopeException("message is not a MessageEnvelope");
    }

    private void deadLetter(Message message, Channel channel, long deliveryTag, Exception cause)
            throws IOException {
        log.error("User event moved to the dead-letter queue", cause);
        // DLQ dùng chung cho mọi service: ghi lại ai đã bỏ message.
        message.getMessageProperties().setHeader(FAILED_CONSUMER_HEADER, consumerName);
        rabbit.send(MessagingTopology.DEAD_LETTER_EXCHANGE, originalRoutingKey(message), message);
        channel.basicAck(deliveryTag, false);
    }

    /** Số lần queue này đã reject message, do broker đếm trong header {@code x-death}. */
    private long retries(Message message) {
        return rejections(message)
                .mapToLong(death -> death.get("count") instanceof Number count ? count.longValue() : 0)
                .sum();
    }

    /** Message quay lại từ retry queue mang tên queue làm routing key; key lúc phát nằm trong {@code x-death}. */
    private String originalRoutingKey(Message message) {
        return rejections(message)
                .map(death -> death.get("routing-keys"))
                .filter(List.class::isInstance)
                .flatMap(keys -> ((List<?>) keys).stream())
                .map(String::valueOf)
                .findFirst()
                .orElseGet(() -> message.getMessageProperties().getReceivedRoutingKey());
    }

    private Stream<Map<?, ?>> rejections(Message message) {
        if (!(message.getMessageProperties().getHeaders().get("x-death") instanceof List<?> deaths)) {
            return Stream.empty();
        }
        return deaths.stream()
                .filter(Map.class::isInstance)
                .<Map<?, ?>>map(death -> (Map<?, ?>) death)
                .filter(death -> queue.equals(String.valueOf(death.get("queue")))
                        && "rejected".equals(String.valueOf(death.get("reason"))));
    }
}
