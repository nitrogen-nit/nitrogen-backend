package vn.nitrogen;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Application chỉ dùng cho test của thư viện nitrogen-platform.
 *
 * <p>Thư viện không có main class; {@code @SpringBootTest} trong
 * {@code vn.nitrogen.platform} và {@code vn.nitrogen.integration} tìm lên package cha
 * và dừng ở đây. Context chỉ gồm common + platform + integration, đúng phần mà
 * mọi service nhận được khi phụ thuộc thư viện này.
 */
@SpringBootApplication
@EnableScheduling
public class PlatformTestApplication {
}
