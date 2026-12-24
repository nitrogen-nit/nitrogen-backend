package vn.nitrogen;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Application chỉ dùng cho test của thư viện: common + platform + integration + replica. */
@SpringBootApplication
@EnableScheduling
public class ReplicaTestApplication {
}
