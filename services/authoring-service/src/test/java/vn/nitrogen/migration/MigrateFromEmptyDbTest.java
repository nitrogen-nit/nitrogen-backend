package vn.nitrogen.migration;

import nitrogen.testing.support.AbstractMigrateFromEmptyDbTest;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Flyway của authoring-service chạy sạch từ database rỗng. Phần chung (lịch sử Flyway,
 * outbox, không có schema của service khác) nằm ở lớp cha.
 *
 * <p>Service chưa có bảng nghiệp vụ nào; test vẫn chạy để giữ đường "cài mới"
 * được kiểm ngay từ migration đầu tiên.
 */
@SpringBootTest
class MigrateFromEmptyDbTest extends AbstractMigrateFromEmptyDbTest {

    @Override
    protected String serviceName() {
        return "authoring-service";
    }
}
