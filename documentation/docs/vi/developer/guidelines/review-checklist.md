---
permalink: /developer/guidelines/review-checklist.html
layout: default
title: "Checklist review kiến trúc"
lang: vi
ref: developer/guidelines/review-checklist
---

# Checklist review kiến trúc

Dùng checklist này cho pull request thêm hành vi backend, persistence, REST endpoint, messaging hoặc phụ thuộc giữa module.

## Ranh giới service

- [ ] Service có database, lịch sử Flyway, artifact và cấu hình riêng.
- [ ] Không phụ thuộc Maven module hay database của service khác.
- [ ] ID/contract giữa service và chính sách trạng thái người dùng được nêu rõ.
- [ ] Bảng `integration` dùng chung vẫn nằm cục bộ trong database của từng service.

## Ranh giới module

- [ ] Code mới thuộc module sở hữu use case.
- [ ] Gọi giữa module đi qua `api`, `dto` hoặc `events` đã được ghi tài liệu.
- [ ] Phụ thuộc module mới được khai báo trong `@ApplicationModule(allowedDependencies = ...)`.
- [ ] Spring Modulith verification và test ArchUnit xanh.

## API công khai và event

- [ ] Facade công khai của module thể hiện ý định nghiệp vụ, không lộ repository hay entity.
- [ ] DTO đủ ổn định để module khác dùng.
- [ ] Event mới là bất biến và có version.

## REST chỉ dùng DTO

- [ ] Base path bắt đầu bằng `/api/v1`.
- [ ] Path resource dùng danh từ số nhiều và kebab-case.
- [ ] Body request và response là DTO.
- [ ] DTO input có Bean Validation.
- [ ] Contract OpenAPI/JSON Schema được cập nhật khi contract công khai thay đổi.

## Quyền sở hữu repository

- [ ] Repository nằm trong package `repository` của module sở hữu.
- [ ] Repository chỉ được dùng bởi `service` hoặc `api` của module sở hữu.
- [ ] Controller không gọi repository.
- [ ] `EntityManager` chỉ dùng trong repository tuỳ biến có tên rõ ràng.

## Ranh giới transaction

- [ ] `@Transactional` chỉ khai báo trong `service`.
- [ ] Mọi `@Service` khai báo `@Transactional` trên class hoặc một method public.
- [ ] Phạm vi transaction khớp một use case.
- [ ] Không controller, repository, entity, DTO hay class cấu hình nào mở transaction.

## Tham chiếu UUID giữa module

- [ ] Không có association JPA trỏ sang module khác.
- [ ] Tham chiếu database sang module khác dùng `UUID`.
- [ ] Trường ID trỏ sang module khác có `@ModuleReference("<module>")`.
- [ ] Khoá ngoại chỉ nằm trong database của service sở hữu; toàn vẹn giữa service có chính sách API/event rõ ràng.

## Quyền sở hữu Flyway

- [ ] Migration nằm dưới `db/migration/<module>/`.
- [ ] Tên file migration có tên module sở hữu ngay sau version.
- [ ] Version migration là duy nhất.
- [ ] Migration chỉ ghi vào schema của module sở hữu.
- [ ] Mọi tham chiếu giữa schema được ghi tài liệu và duyệt trong test kiến trúc.

## Gọi hệ thống ngoài và outbox

- [ ] Không gọi HTTP/RabbitMQ/S3/MinIO trong transaction DB.
- [ ] Việc cần publish sau commit và không được mất dùng outbox của `integration`.
- [ ] Hành vi retry và idempotency rõ ràng.
- [ ] Payload event mới có JSON Schema trong `contracts/json-schema/messages/` và một dòng trong `contracts/CHANGELOG.md`.
- [ ] Consumer RabbitMQ đi qua `RabbitIdempotentConsumer` và chỉ bật ở `@Profile("worker")`.

## Bảo mật

- [ ] Endpoint đọc theo id và endpoint ghi kiểm tra chủ sở hữu hoặc quyền cần thiết.
- [ ] Issuer, audience, dạng subject và ánh xạ role/scope của JWT có test.
- [ ] Mỗi endpoint gắn đúng một annotation quyền; quyền trên bản ghi kiểm bằng `AccessPolicy`.
- [ ] Code lấy người gọi qua `@AuthenticationPrincipal NitrogenPrincipal` hoặc `AuthenticatedUser`, không lấy user id từ body hay path.
- [ ] Credential dạng cookie/bearer và hành vi CSRF khớp với filter chain thực tế.
- [ ] Endpoint yêu cầu đúng xác thực và phân quyền.
- [ ] Response lỗi không lộ stack trace, SQL hay chi tiết hạ tầng.
- [ ] Secret đọc từ biến môi trường hoặc secret store, không bao giờ commit.

## Test

- [ ] Unit test bao phủ logic nghiệp vụ.
- [ ] Integration test bao phủ hành vi PostgreSQL/Flyway khi persistence thay đổi.
- [ ] Test kiến trúc được cập nhật khi thêm module hoặc quy tắc ranh giới mới.
- [ ] Có fixture âm cho quy tắc kiến trúc mới.

## Observability

- [ ] Log có correlation ID khi có ngữ cảnh request.
- [ ] Use case quan trọng có metric/trace có ý nghĩa.
- [ ] Hành vi health/readiness khớp với phụ thuộc vừa thêm.

## Tài liệu và ADR

- [ ] README hoặc tài liệu được cập nhật cho quy ước mới, ở cả bản tiếng Việt và tiếng Anh.
- [ ] Thêm hoặc sửa ADR cho quyết định kiến trúc mới.
