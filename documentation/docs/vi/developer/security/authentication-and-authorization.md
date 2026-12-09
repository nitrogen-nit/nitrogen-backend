---
permalink: /developer/security/authentication-and-authorization.html
layout: default
title: "Authentication và authorization hiện tại"
last_reviewed: 2026-12-09
lang: vi
ref: developer/security/authentication-and-authorization
---

# Authentication và authorization hiện tại

## Filter chain dùng chung

SecurityConfig nằm trong libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/. Mỗi service dùng STATELESS, tắt HTTP Basic và form login. Resource server JWT được bật khi Spring tạo được JwtDecoder, thường qua issuer-uri hoặc jwk-set-uri.

Public GET gồm actuator health/info/prometheus; Swagger/OpenAPI được mở. Public POST lấy từ nitrogen.security.public-post-endpoints; chỉ identity-service hiện khai báo đăng ký và xác minh email. Các request còn lại yêu cầu authentication.

CSRF vẫn bật kể cả khi JWT được cấu hình, chỉ miễn public POST đã khai báo. Vì vậy bearer POST nghiệp vụ có thể bị từ chối nếu thiếu CSRF token; tài liệu không coi luồng ghi bằng bearer là đã sẵn sàng production. Cần quyết định và kiểm thử chính sách CSRF theo loại credential trước khi thay đổi code.

## Token và định danh

AuthenticatedUser.id(authentication) đọc Authentication.getName() và parse thành UUID. Với cấu hình JWT mặc định, tên lấy từ sub. Contract hiện tại yêu cầu issuer phát sub đúng UUID userId Nitrogen; không còn cổng AccountResolver hoặc ánh xạ (iss, sub) trong code.

Không thể đổi sang issuer có subject riêng bằng cách chỉ sửa URL và giả định subject đó trùng users.id. Muốn dùng issuer ngoài cần thiết kế liên kết danh tính hoặc một claim userId tin cậy, rồi sửa converter/kiểm thử tương ứng.

## Cấu hình resource server

Ví dụ khi chạy một service với issuer đã được triển khai và đáp ứng contract subject:

```bash
SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI=https://issuer.example.com \
  ./scripts/run-web-dev.sh practice-service
```

Đây là URL ví dụ, không phải server trong Compose. JWK Set có thể cấu hình qua SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI. Chỉ đặt JWKS URI không tự bảo đảm issuer được kiểm tra; yêu cầu audience, scope, role và danh tính service caller phải được cấu hình/kiểm thử tường minh. Không nhận ID token làm access token.

## Chức năng đã có và còn thiếu

Identity hiện có POST /api/v1/auth/registrations và POST /api/v1/auth/email-verifications. Schema có bảng refresh/reset/OAuth không đồng nghĩa đã có HTTP login, phát access token, refresh hoặc reset password. Chưa có Keycloak/Authorization Server trong repo.

Practice lấy caller cho thao tác tạo và liệt kê attempt. Tuy nhiên GET /api/v1/practice-attempts/{attemptId} hiện gọi findById(attemptId) mà chưa kiểm chủ sở hữu. Đây là giới hạn cần sửa ở code và test riêng; cập nhật tài liệu không thay đổi hành vi này.

Service không hỏi Identity về trạng thái tài khoản mỗi request. JWT hợp lệ không chứng minh user hiện chưa bị khoá; cần chốt TTL, thu hồi hoặc projection/introspection phù hợp. Role toàn cục và quyền tài nguyên chưa hoàn thiện; prefix internal hay chạy ở mạng riêng không tự tạo authorization.

Xem [Identity]({{ '/developer/services/identity.html' | relative_url }}), [REST conventions]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}) và [review checklist]({{ '/developer/guidelines/review-checklist.html' | relative_url }}).
