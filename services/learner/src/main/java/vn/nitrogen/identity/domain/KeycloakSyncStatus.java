package vn.nitrogen.identity.domain;

/** Trạng thái khoá ở Nitrogen đã được áp dụng ở Keycloak hay chưa. */
public enum KeycloakSyncStatus {
    PENDING,
    SUCCEEDED,
    /** Thử lại không giải quyết được, ví dụ user đã bị xoá ở Keycloak. */
    FAILED
}
