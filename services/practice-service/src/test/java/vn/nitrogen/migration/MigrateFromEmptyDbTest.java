package vn.nitrogen.migration;

import static org.assertj.core.api.Assertions.assertThat;

import nitrogen.testing.support.AbstractMigrateFromEmptyDbTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Flyway của practice-service chạy sạch từ database rỗng. Phần chung (lịch sử Flyway,
 * outbox, không có schema của service khác) nằm ở lớp cha.
 */
@SpringBootTest
class MigrateFromEmptyDbTest extends AbstractMigrateFromEmptyDbTest {

    @Override
    protected String serviceName() {
        return "practice-service";
    }

    @Test
    void attemptUserIdHasNoForeignKeyIntoAnotherDatabase() throws Exception {
        // identity.users nằm ở database của identity-service; user_id chỉ là UUID trần.
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'practice.practice_attempts'::regclass
                  AND contype = 'f'
                """)).isEmpty();
    }

    @Test
    void createsPracticeRuntimeTables() throws Exception {
        assertThat(tableNames("practice")).contains(
                "practice_attempts", "attempt_items", "exercise_responses",
                "grading_runs", "attempt_topic_results");
    }

    @Test
    void createsCompositeForeignKeyFromTopicResultToGradingRun() throws Exception {
        // FK (grading_run_id, attempt_id) → grading_runs(id, attempt_id) là thứ
        // duy nhất chặn được một topic result trỏ vào grading run của attempt khác.
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'practice.attempt_topic_results'::regclass
                  AND contype = 'f'
                  AND array_length(conkey, 1) = 2
                """)).contains("fk_topic_result_run");
    }

    @Test
    void createsPartialUniqueIndexForActiveAttempt() throws Exception {
        // Partial unique index là cách duy nhất diễn đạt "mỗi user chỉ một
        // attempt đang mở cho một origin" ở tầng database.
        assertThat(query("""
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'practice'
                  AND tablename = 'practice_attempts'
                  AND indexdef LIKE '%WHERE%'
                """)).contains(
                "uk_attempt_active_origin",
                "uk_attempt_resume_key_hash",
                "uk_attempt_idempotency");
    }
}
