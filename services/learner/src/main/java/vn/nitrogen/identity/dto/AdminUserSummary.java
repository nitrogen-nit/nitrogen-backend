package vn.nitrogen.identity.dto;

import java.time.Instant;
import java.util.UUID;

/** @param keycloakSync {@code PENDING}, {@code SUCCEEDED}, {@code FAILED}; {@code null} khi chưa từng khoá */
public record AdminUserSummary(
        UUID id,
        String email,
        String displayName,
        String status,
        String keycloakSync,
        Instant createdAt) {
}
