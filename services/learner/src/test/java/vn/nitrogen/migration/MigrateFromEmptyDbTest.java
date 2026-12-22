package vn.nitrogen.migration;

import static org.assertj.core.api.Assertions.assertThat;

import nitrogen.testing.support.AbstractMigrateFromEmptyDbTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Flyway của learner chạy sạch từ database rỗng. Phần chung (lịch sử Flyway,
 * outbox, không có schema của service khác) nằm ở lớp cha.
 */
@SpringBootTest
class MigrateFromEmptyDbTest extends AbstractMigrateFromEmptyDbTest {

    @Override
    protected String serviceName() {
        return "learner";
    }

    @Test
    void createsAdministrationAuditLogTable() throws Exception {
        assertThat(tableNames("administration")).contains("audit_logs");
    }

    @Test
    void createsAdministrationAuditLogIndexes() throws Exception {
        assertThat(query("""
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'administration'
                  AND tablename = 'audit_logs'
                """)).contains(
                "ix_audit_logs_target",
                "ix_audit_logs_actor_time",
                "ix_audit_logs_correlation_id");
    }

    @Test
    void createsAdministrationAuditLogConstraints() throws Exception {
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'administration.audit_logs'::regclass
                """)).contains(
                "audit_logs_pkey",
                "chk_audit_action_not_blank",
                "chk_audit_target_type_not_blank",
                "chk_audit_correlation_id_not_blank");
    }

    @Test
    void createsIdentityUserUniquenessAndChecks() throws Exception {
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'identity.users'::regclass
                """)).contains("users_pkey", "chk_user_status", "chk_user_version");

        assertThat(query("""
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'identity'
                  AND tablename = 'users'
                """)).contains("uk_users_email");
    }

    @Test
    void createsIdentityAccountTables() throws Exception {
        assertThat(tableNames("identity")).contains(
                "users",
                "user_roles",
                "oauth_accounts",
                "refresh_tokens",
                "password_reset_tokens");
    }

    @Test
    void expandsIdentityUsersWithAccountColumns() throws Exception {
        assertThat(query("""
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'identity'
                  AND table_name = 'users'
                """)).contains(
                "password_hash",
                "email_verified",
                "email_verified_at",
                "timezone",
                "last_login_at");
    }

    @Test
    void createsIdentityAccountIndexes() throws Exception {
        assertThat(query("""
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'identity'
                """)).contains(
                "ix_user_roles_role",
                "uk_oauth_issuer_subject",
                "ix_oauth_user_id",
                "uk_refresh_tokens_hash",
                "ix_refresh_tokens_user_active",
                "uk_password_reset_tokens_hash",
                "ix_password_reset_tokens_user_active")
                .doesNotContain("uk_oauth_provider_subject");
    }

    @Test
    void createsIdentityAccountConstraints() throws Exception {
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE connamespace = 'identity'::regnamespace
                """)).contains(
                "chk_users_email_verified_at",
                "chk_users_timezone_not_blank",
                "chk_user_roles_role_not_blank",
                "chk_oauth_provider_not_blank",
                "chk_oauth_subject_not_blank",
                "chk_oauth_version",
                "chk_refresh_token_hash_not_blank",
                "chk_refresh_token_expiry",
                "chk_refresh_token_version",
                "chk_reset_token_hash_not_blank",
                "chk_reset_token_expiry",
                "chk_reset_token_version");
    }

    @Test
    void createsAdministrationSecurityEventTable() throws Exception {
        assertThat(tableNames("administration")).contains("security_events");
    }

    @Test
    void createsAdministrationSecurityEventIndexes() throws Exception {
        assertThat(query("""
            SELECT indexname
            FROM pg_indexes
            WHERE schemaname = 'administration'
              AND tablename = 'security_events'
            """)).contains(
                "ix_security_events_actor_time",
                "ix_security_events_type_time",
                "ix_security_events_correlation_id",
                "ix_security_events_ip_time");
    }

    @Test
    void createsAdministrationSecurityEventConstraints() throws Exception {
        assertThat(query("""
            SELECT conname
            FROM pg_constraint
            WHERE conrelid = 'administration.security_events'::regclass
            """)).contains(
                "security_events_pkey",
                "chk_security_event_type",
                "chk_security_event_severity",
                "chk_security_event_outcome",
                "chk_security_event_correlation_id_not_blank");
    }
}
