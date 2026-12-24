package vn.nitrogen.identity.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record MeResponse(UUID id, String email, String displayName, String status,
                         Set<String> roles, Instant createdAt) {
}
