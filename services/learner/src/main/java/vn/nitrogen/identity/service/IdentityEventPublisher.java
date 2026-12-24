package vn.nitrogen.identity.service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.domain.UserStatus;
import vn.nitrogen.integration.api.OutboxApi;
import vn.nitrogen.integration.dto.AppendOutboxCommand;
import vn.nitrogen.platform.observability.CorrelationId;

/** Dựng payload event tài khoản (không email, không token) và ghi vào outbox trong transaction hiện tại. */
@Profile("core")
@Component
class IdentityEventPublisher {

    private final OutboxApi outbox;

    IdentityEventPublisher(OutboxApi outbox) {
        this.outbox = outbox;
    }

    void userProvisioned(User user, String issuer, String subject, Instant at) {
        Map<String, Object> payload = base(user, issuer, subject);
        payload.put("provisionedAt", at.toString());
        append(user, IdentityEvents.USER_PROVISIONED, IdentityEvents.USER_PROVISIONED_ROUTING_KEY, payload);
    }

    /** Gọi sau khi đã flush: {@code version} là {@code row_version} mới, consumer dựa vào nó để bỏ event cũ. */
    void userStatusChanged(User user, String issuer, String subject, UserStatus previous, Instant at) {
        Map<String, Object> payload = base(user, issuer, subject);
        payload.put("previousStatus", previous.name());
        payload.put("changedAt", at.toString());
        append(user, IdentityEvents.USER_STATUS_CHANGED, IdentityEvents.USER_STATUS_CHANGED_ROUTING_KEY, payload);
    }

    private static Map<String, Object> base(User user, String issuer, String subject) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", user.getId().toString());
        payload.put("issuer", issuer);
        payload.put("subject", subject);
        payload.put("status", user.getStatus().name());
        payload.put("version", user.getRowVersion());
        return payload;
    }

    private void append(User user, String type, String routingKey, Map<String, Object> payload) {
        outbox.append(new AppendOutboxCommand(IdentityEvents.USER_AGGREGATE, user.getId(), type, routingKey,
                IdentityEvents.SCHEMA_VERSION, CorrelationId.currentUuidOrNew(), null, payload));
    }
}
