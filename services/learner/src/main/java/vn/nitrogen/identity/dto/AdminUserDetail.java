package vn.nitrogen.identity.dto;

import java.util.Set;

/** @param roles role hiệu lực, đọc trực tiếp từ Keycloak */
public record AdminUserDetail(AdminUserSummary user, Set<String> roles) {
}
