---
permalink: /developer/guidelines/rest-api-conventions.html
layout: default
title: "Quy ước REST API"
lang: vi
ref: developer/guidelines/rest-api-conventions
---

# Quy ước REST API

Nitrogen mở REST API qua tầng `web` của từng module nghiệp vụ. Contract OpenAPI nằm ở `contracts/openapi/nitrogen-api.yaml`; code controller không được lệch khỏi contract đó.

## Đường dẫn

- Base path là `/api/v1`.
- Resource dùng danh từ số nhiều: `/api/v1/practice-attempts`.
- Các đoạn path dùng kebab-case.
- Không đặt động từ trong URL. Dùng HTTP method cho hành động.
- Chỉ dùng endpoint dạng lệnh khi URL theo resource không rõ nghĩa; ghi lý do trong API contract và PR.

## Ranh giới DTO

- Body request và response dùng DTO trong package `dto`.
- Controller không nhận hay trả entity JPA, kể cả qua wrapper như `ResponseEntity<Entity>`, `List<Entity>`, `Page<Entity>` hay `Optional<Entity>`.
- Không dùng `Map<String, Object>` làm REST contract công khai, trừ khi cấu trúc cố ý động và đã mô tả trong OpenAPI hoặc JSON Schema.
- Dùng annotation Bean Validation trên DTO request.

## Mã trạng thái

- `200 OK`: đọc thành công, hoặc cập nhật idempotent có body trả về.
- `201 Created`: đã tạo resource; kèm `Location` khi resource có URL ổn định.
- `202 Accepted`: đã nhận lệnh bất đồng bộ.
- `204 No Content`: lệnh thành công, không có body.
- `400 Bad Request`: input không hợp lệ.
- `401 Unauthorized`: không có xác thực hợp lệ.
- `403 Forbidden`: đã xác thực nhưng không có quyền.
- `404 Not Found`: resource không tồn tại hoặc người gọi không được thấy.
- `409 Conflict`: xung đột trạng thái, lệnh trùng hoặc xung đột optimistic lock.
- `422 Unprocessable Entity`: request đúng cú pháp nhưng vi phạm quy tắc nghiệp vụ.

## Lỗi

- Response lỗi theo RFC 7807 `application/problem+json`, do `GlobalExceptionHandler` tạo:

  | Trường | Ý nghĩa |
  |---|---|
  | `type` | `https://docs.nitrogen.vn/errors/<error_code>` |
  | `title`, `status`, `detail` | Trường chuẩn của ProblemDetail |
  | `errorCode` | Tên `ErrorCode` ổn định; client rẽ nhánh theo trường này, không bao giờ theo `detail` |
  | `fields` | Chỉ có khi lỗi validate: `"<field>: <message>"` |

- Service ném `BusinessException(ErrorCode, status, message)`; controller không tự dựng response lỗi.
- Lỗi Bean Validation và body không đọc được map thành `400 VALIDATION_FAILED`; exception ngoài dự kiến map thành `500 INTERNAL_ERROR` với thông điệp chung.
- Không lộ stack trace, chi tiết SQL, tên bảng hay exception của driver.
- Mọi response, kể cả lỗi, có header `X-Correlation-ID` để nối log với lỗi phía client.

## Phân trang, lọc và sắp xếp

- Endpoint có phân trang dùng `page`, `size` và `sort`.
- `sort` dùng tên trường ổn định trong DTO/API contract, không dùng tên cột database.
- Bộ lọc phải là query parameter tường minh. Tránh map gom mọi thứ trong controller.
- Kích thước trang mặc định phải được ghi rõ và có giới hạn.

## Correlation và idempotency

- Nhận `X-Correlation-ID` từ bên gọi khi hợp lệ; tự sinh khi thiếu (xem [observability]({{ '/admin/observability.html' | relative_url }})).
- Trả correlation ID trong header response `X-Correlation-ID`.
- Endpoint lệnh quan trọng nên idempotent và ghi rõ cách xử lý khi gửi lại. Ví dụ, một endpoint tạo attempt có thể nhận khóa idempotency trong `StartPracticeAttemptRequest.idempotencyKey`.

## Bảo mật

- Mọi endpoint mặc định cần xác thực; request ẩn danh nhận `401`, không phải `403`.
- Endpoint công khai được liệt kê tường minh trong `platform/security/SecurityConfig`, gồm `POST /api/v1/auth/registrations`, `POST /api/v1/auth/email-verifications`, `GET /actuator/health/**`, `/actuator/info`, `/actuator/prometheus` và OpenAPI/Swagger UI. Method tương ứng gắn `@PublicEndpoint`.
- JWT resource server bật khi có `nitrogen.security.jwt.issuer-uri`. Mỗi endpoint gắn đúng một annotation quyền (`@PublicEndpoint`, `@AuthenticatedEndpoint`, `@TeacherEndpoint`, `@AdminEndpoint`, `@InternalAccountReadEndpoint`); quyền trên bản ghi kiểm bằng `AccessPolicy`; xem [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).
- CSRF tắt vì API chỉ xác thực bằng header `Authorization: Bearer`. Đường xác thực bằng cookie (BFF, session) trong tương lai phải bật lại CSRF.
- Việc filter chain mở management và Swagger không thay cho kiểm soát truy cập ở gateway production.

## Kiểm soát

Các quy tắc đang được kiểm tra tự động:

- Class `@RestController` nằm trong `web`.
- REST controller không phụ thuộc repository hay `EntityManager`.
- REST controller không giữ trạng thái instance có thể thay đổi.
- Chữ ký method REST không lộ kiểu JPA/domain, kể cả qua wrapper generic.
- Cấm ranh giới transaction ở controller.

Review checklist bao phủ các quy tắc cố ý không tự động hoá, như cách đặt tên URL, lý do dùng endpoint dạng lệnh, và logic nghiệp vụ có quá lớn cho controller hay không.
