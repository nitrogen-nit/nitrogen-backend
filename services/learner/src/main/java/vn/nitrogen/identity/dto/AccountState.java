package vn.nitrogen.identity.dto;

import java.util.UUID;

/**
 * Trạng thái tài khoản cho service khác. Không mang email.
 *
 * @param version {@code users.row_version}, cùng nguồn với {@code version} trong event {@code core.User*}
 */
public record AccountState(UUID userId, String issuer, String subject, String status, long version) {
}
