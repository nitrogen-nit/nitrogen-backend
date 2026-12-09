---
permalink: /
layout: default
title: "Tài liệu Nitrogen"
last_reviewed: 2026-12-09
lang: vi
ref: home
---

# Tài liệu Nitrogen

Tài liệu phát triển và vận hành cho cấu trúc Maven multi-module hiện tại của Nitrogen. Hệ thống gồm các service learner, authoring, delivery và notification. Mọi trang có bản tiếng Anh; dùng nút **English** ở đầu trang để chuyển.

| Công việc | Điểm bắt đầu |
|---|---|
| Hiểu cấu trúc service và thư viện | [Kiến trúc hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}) |
| Setup Docker, chạy một service hoặc debug bằng IntelliJ | [Setup local]({{ '/developer/setup.html' | relative_url }}) |
| Nhận task, tạo nhánh, commit và mở PR | [Quy trình phát triển]({{ '/developer/development-process.html' | relative_url }}) |
| Cấu hình xác thực và hiểu giới hạn hiện tại | [Authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}) |
| Chạy test, xem coverage và CI | [Kiểm thử và phát hành]({{ '/developer/testing-and-release.html' | relative_url }}) |
| Tra dữ liệu của từng dịch vụ | [Service/module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}) |
| Hiểu API và dữ liệu của một service | [Identity]({{ '/developer/services/identity.html' | relative_url }}), [Practice]({{ '/developer/services/practice.html' | relative_url }}) |
| Tra nghĩa một thuật ngữ | [Thuật ngữ]({{ '/developer/glossary.html' | relative_url }}) |
| Biết vì sao kiến trúc như hiện tại | [Quyết định kiến trúc]({{ '/developer/decisions/index.html' | relative_url }}) |
| Cấu hình và vận hành | [Environment và secrets]({{ '/admin/environment-and-secrets.html' | relative_url }}), [observability]({{ '/admin/observability.html' | relative_url }}) |
| Xử lý sự cố | [Xử lý sự cố]({{ '/admin/troubleshooting.html' | relative_url }}) |

## Trạng thái đã đối chiếu mã nguồn

| Thành phần | Hiện trạng |
|---|---|
| Bố cục | Bốn ứng dụng Spring Boot (learner, authoring, delivery, notification) dưới services/, ba thư viện dưới libs/, parent POM ở gốc |
| Module identity (learner) | Có đăng ký và xác minh email; có schema tài khoản/role/OAuth/token; chưa phát access token, chưa có endpoint login/refresh/reset password |
| Module practice (delivery) | Tạo và liệt kê attempt của caller từ UUID subject; GET theo attemptId hiện chưa ràng buộc chủ sở hữu |
| authoring; progress/flashcard trong learner; notification | Mới có schema; chưa có code nghiệp vụ |
| Messaging | Outbox/publisher và idempotent consumer dùng chung mã thư viện, dữ liệu integration riêng trong từng database |
| Security | JWT resource server bật khi có JwtDecoder; CSRF vẫn bật ngoài public POST; role, audience contract và chính sách thu hồi/quyền tài nguyên cần hoàn thiện |

Danh sách và trạng thái ADR nằm ở [quyết định kiến trúc]({{ '/developer/decisions/index.html' | relative_url }}). Quyết định đang áp dụng là [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}). ADR monolith đã được gỡ; các quy tắc module còn giá trị nằm trong [ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}), [coding conventions]({{ '/developer/guidelines/coding-conventions.html' | relative_url }}) và ADR 0002–0003.
