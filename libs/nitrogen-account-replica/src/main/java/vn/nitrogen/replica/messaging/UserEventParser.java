package vn.nitrogen.replica.messaging;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import vn.nitrogen.platform.messaging.InvalidMessageEnvelopeException;
import vn.nitrogen.platform.messaging.MessageEnvelope;
import vn.nitrogen.replica.domain.KnownUser;

/**
 * Đọc payload {@code core.user-provisioned.v1} và {@code core.user-status-changed.v1}. Bỏ qua
 * field lạ: thêm field tuỳ chọn không phải breaking change.
 */
final class UserEventParser {

    private static final Set<String> MESSAGE_TYPES = Set.of("core.UserProvisioned", "core.UserStatusChanged");
    private static final int SCHEMA_VERSION = 1;

    private UserEventParser() {
    }

    static KnownUser parse(MessageEnvelope envelope) {
        if (!MESSAGE_TYPES.contains(envelope.messageType()) || envelope.schemaVersion() != SCHEMA_VERSION) {
            throw new InvalidMessageEnvelopeException("unsupported message "
                    + envelope.messageType() + " v" + envelope.schemaVersion());
        }
        JsonNode payload = envelope.payload();
        JsonNode version = payload.get("version");
        if (version == null || !version.isIntegralNumber() || version.longValue() < 0) {
            throw new InvalidMessageEnvelopeException("payload.version must be a non-negative integer");
        }
        // Event chỉ chứng minh trạng thái lúc nó xảy ra, không phải lúc nó tới. Đồng hồ learner chạy
        // nhanh cũng không được kéo dài hạn.
        Instant now = Instant.now();
        Instant verifiedAt = envelope.occurredAt().isBefore(now) ? envelope.occurredAt() : now;
        return new KnownUser(text(payload, "issuer"), text(payload, "subject"), userId(payload),
                text(payload, "status"), version.longValue(), verifiedAt);
    }

    private static UUID userId(JsonNode payload) {
        try {
            return UUID.fromString(text(payload, "userId"));
        } catch (InvalidMessageEnvelopeException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new InvalidMessageEnvelopeException("payload.userId must be a UUID");
        }
    }

    private static String text(JsonNode payload, String field) {
        JsonNode value = payload.get(field);
        if (value == null || !value.isString() || value.stringValue().isBlank()) {
            throw new InvalidMessageEnvelopeException("payload." + field + " must be a non-blank string");
        }
        return value.stringValue();
    }
}
