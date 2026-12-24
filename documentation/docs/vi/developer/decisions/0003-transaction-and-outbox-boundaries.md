---
permalink: /developer/decisions/0003-transaction-and-outbox-boundaries.html
layout: default
title: "0003 Ranh giới transaction và outbox"
lang: vi
ref: developer/decisions/0003-transaction-and-outbox-boundaries
---

# 0003 Ranh giới transaction và outbox

## Trạng thái

Accepted.

## Bối cảnh

Nitrogen dùng PostgreSQL cho trạng thái gốc và RabbitMQ cho việc bất đồng bộ.
Giữ transaction database trong khi gọi HTTP, RabbitMQ hay object storage có thể
làm cạn connection pool và kéo độ trễ của hệ thống ngoài vào các thao tác ghi chính.

Thiết kế hiện tại đã dùng bảng outbox trong schema `integration` thay cho event
publication registry của Spring Modulith.

## Quyết định

`@Transactional` chỉ đặt trong package `service`.

Controller, repository, DTO, entity, class cấu hình và event handler không sở hữu
ranh giới transaction, trừ khi một ADR sau này nêu rõ ngoại lệ cụ thể.

Không gọi hệ thống bên ngoài trong transaction database. Việc cần gửi đi sau khi
commit và không được mất thì đi qua outbox:

- ghi trạng thái domain và dòng outbox trong một transaction (`OutboxApi.append`, `Propagation.MANDATORY`);
- commit;
- `OutboxPublisher` (profile web) nhận các dòng bằng lease và gọi RabbitMQ ngoài mọi transaction;
- lưu trạng thái retry trong `integration.outbox_events` và trạng thái chống trùng của consumer trong `integration.processed_messages`.

Chi tiết: [messaging, outbox và consumer idempotent]({{ '/developer/architecture/messaging.html' | relative_url }}).

## Hệ quả

Phạm vi transaction của từng use case hiện rõ. Controller mỏng và không giữ
connection trong lúc serialize. Repository không vô tình chia một use case thành
nhiều transaction nhỏ.

Outbox thêm một ít code vận hành, nhưng cho phép retry và tránh có hai cơ chế
event bền vững trong cùng backend.

## Phương án đã cân nhắc

- Controller có transaction: đơn giản lúc đầu, nhưng giữ connection DB cho cả phần việc của web.
- Repository sở hữu transaction: che mất ranh giới use case và làm thao tác ghi nhiều bước không còn nguyên tử.
- Gửi thẳng lên RabbitMQ trong transaction: có thể mất hoặc trùng message khi commit lỗi.
- Event publication registry của Spring Modulith: mạnh, nhưng thêm cơ chế event bền vững thứ hai và các bảng không có trong thiết kế database hiện tại.

## Kiểm soát

- `TransactionBoundaryTest` chặn `@Transactional` ở class hoặc method ngoài `service`.
- `AbstractModuleServiceTest` yêu cầu mọi `@Service` khai báo ranh giới transaction.
- Test repository của module chặn khai báo transaction ở repository.
- `NoExternalCallInTransactionTest` chặn gọi HTTP/RabbitMQ/S3/MinIO từ method hoặc class có transaction.
- CI chạy các quy tắc này trong job `backend-architecture-test`.

## Áp dụng trong quản trị tài khoản

Thao tác quản trị phải chạy tuần tự trong lúc gọi Keycloak, nên dùng lease có thời hạn
(`AdminLeaseRepository`) thay cho lock của transaction. `AdminUserService` gọi Keycloak khi không
mở transaction nào, rồi mới mở transaction ngắn, xác nhận còn giữ lease và ghi dữ liệu cùng audit.
Xem [luồng admin]({{ '/developer/services/identity.html' | relative_url }}#admin-accounts).
