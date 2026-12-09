package vn.nitrogen;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Nitrogen authoring — chương trình học, dữ liệu hoá học, nội dung, ngân hàng câu hỏi,
 * đề thi và định nghĩa mô phỏng.
 *
 * <p>Module nghiệp vụ: {@code curriculum}, {@code chemistry}, {@code content}, {@code assessment}, {@code examination}, {@code simulation}. Service có database riêng; giao tiếp với service
 * khác chỉ qua event (outbox → RabbitMQ) hoặc HTTP, không đọc database của nhau
 * (ADR 0004). Bên trong service vẫn là modular monolith: Spring Modulith giữ
 * ranh giới giữa các module như trước.
 *
 * <p>Một artifact, hai chế độ chạy, ghép với profile môi trường:
 * <ul>
 *   <li>{@code --spring.profiles.active=web,local} — REST ở máy local</li>
 *   <li>{@code --spring.profiles.active=worker,dev} — worker ở development</li>
 *   <li>{@code --spring.profiles.active=web,prod} — REST ở production</li>
 * </ul>
 */
@SpringBootApplication
@Modulithic(systemName = "Nitrogen Authoring", sharedModules = { "common", "platform" })
@EnableScheduling
public class AuthoringApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthoringApplication.class, args);
    }
}
