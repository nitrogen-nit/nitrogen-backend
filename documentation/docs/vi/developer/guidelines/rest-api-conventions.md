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

- Response lỗi theo RFC 7807 `application/problem+json`, do `GlobalExceptionHandler` tạo; lỗi xác thực ở tầng filter do `ProblemAuthenticationEntryPoint` tạo với cùng định dạng:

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
- JWT resource server bật khi có `nitrogen.security.jwt.issuer-uri`. Mỗi endpoint gắn đúng một annotation quyền (`@PublicEndpoint`, `@ProfileBootstrapEndpoint`, `@AuthenticatedEndpoint`, `@TeacherEndpoint`, `@AdminEndpoint`, `@InternalAccountReadEndpoint`); quyền trên bản ghi kiểm bằng `AccessPolicy`; xem [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).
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

## REST và internal API catalog {#api-contract-audit}

Hai nguồn tích hợp là `contracts/openapi/nitrogen-api.yaml` và `contracts/openapi/learner-internal-api.yaml`. Bảng dưới liệt kê mapping từ controller production của profile `web`. Cổng local là `8081` cho learner và `8083` cho delivery.

| Service | Method và path | Controller method | Request / response thành công |
|---|---|---|---|
| Learner | `POST /api/v1/auth/registrations` | `AuthController.register` | `RegisterUserRequest` → `202 RegistrationAcceptedResponse`, cả email mới và email đã tồn tại. |
| Learner | `POST /api/v1/auth/email-verifications` | `AuthController.verifyEmail` | `VerifyEmailRequest` → `204`. |
| Learner | `GET /api/v1/me` | `MeController.me` | User access token → `200 MeResponse`, tạo hồ sơ nếu cần. |
| Learner | `GET /api/v1/admin/users` | `AdminUserController.search` | `query`, `status`, `page`, `size` → `200 AdminUserPage`. |
| Learner | `GET /api/v1/admin/users/{userId}` | `AdminUserController.get` | Business UUID → `200 AdminUserDetail`, gồm role hiệu lực từ Keycloak nếu có link. |
| Learner | `POST /api/v1/admin/users/{userId}/lock` | `AdminUserController.lock` | `ChangeAccountStatusRequest.reason` → `200 AdminUserSummary`. |
| Learner | `POST /api/v1/admin/users/{userId}/unlock` | `AdminUserController.unlock` | `ChangeAccountStatusRequest.reason` → `200 AdminUserSummary`. |
| Learner | `PUT /api/v1/admin/users/{userId}/roles/{role}` | `AdminUserController.grantRole` | `role` là TEACHER hoặc ADMIN → `204`. |
| Learner | `DELETE /api/v1/admin/users/{userId}/roles/{role}` | `AdminUserController.revokeRole` | `role` là TEACHER hoặc ADMIN → `204`. |
| Delivery | `POST /api/v1/practice-attempts` | `PracticeAttemptController.start` | `StartPracticeAttemptRequest` → `201 PracticeAttemptSummary` + `Location`. |
| Delivery | `GET /api/v1/practice-attempts` | `PracticeAttemptController.findRecentByUser` | `limit` mặc định 20, trong `1..20` → `200 PracticeAttemptSummary[]`. |
| Delivery | `GET /api/v1/practice-attempts/{attemptId}` | `PracticeAttemptController.findById` | UUID → `200 PracticeAttemptSummary` theo owner. |
| Authoring | | | Chưa có REST controller nghiệp vụ. |
| Notification | | | Chưa có REST controller nghiệp vụ. |

| Service | Internal endpoint | Controller | Hành vi |
|---|---|---|---|
| Learner | `GET /internal/v1/accounts/lookup` | `InternalAccountController.lookup` | Query `issuer`, `subject` bắt buộc. Trả `AccountState` hoặc `404 ACCOUNT_NOT_FOUND`. |
| Learner | `GET /internal/v1/accounts` | `InternalAccountController.page` | Query `after` UUID tùy chọn và `limit` mặc định 500. Trả `AccountStatePage` theo thứ tự OAuth link UUID. |

Actuator và springdoc là surface kỹ thuật theo profile, tách khỏi catalog nghiệp vụ. Hai route internal đòi `NitrogenServicePrincipal` với `SCOPE_accounts:read`. Catalog event và matrix producer–consumer nằm ở [Messaging]({{ '/developer/architecture/messaging.html' | relative_url }}).

### Authentication và authorization matrix

| Nhóm API | Anonymous | User chưa có hồ sơ | User active | Service token được learner nhận |
|---|---|---|---|---|
| Learner public POST | Cho phép | Cho phép | Cho phép | Cho phép |
| Learner `GET /api/v1/me` | 401 | Cho phép bootstrap, phụ thuộc verified email | 200 | 403 |
| Learner `GET /internal/v1/accounts[/lookup]` | 401 | 403 | 403, kể cả ADMIN | Cho phép khi có `accounts:read`, 403 nếu thiếu |
| Learner admin search/get | 401 | 403 | Cho phép khi token có ADMIN, còn lại 403 | 403 |
| Learner admin lock/unlock và role mutation | 401 | 403 | Cần ADMIN trong token và vẫn có ADMIN ở Keycloak lúc thực thi. Ràng buộc tự khóa/tự gỡ ADMIN trả 409. | 403 |
| Delivery practice create/list | 401 | 401 nếu learner xác nhận chưa có account | Cho phép với mọi role user đã provision | 401 vì audience service không được cấu hình |
| Delivery practice detail | 401 | Cùng nhánh như create/list | 200 cho owner. Thiếu row hoặc khác owner trả 404. | 401 |

Bảng giả định token và input hợp lệ theo cột, trừ cột anonymous. Nếu JWT/dependency có lỗi thì kết quả theo [security flow]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}). Token bearer sai có thể bị từ chối ở filter trước cả route public.

### Error code catalog

| HTTP | Mã và nguồn thực tế |
|---|---|
| 400 | `VALIDATION_FAILED` từ MVC, enum parse practice và domain policy curriculum. `PASSWORD_POLICY_VIOLATION` từ kiểm giới hạn password của native registration. `EMAIL_VERIFICATION_TOKEN_INVALID` từ native email verification. |
| 401 | `UNAUTHENTICATED` từ `ProblemAuthenticationEntryPoint`, `SecurityExceptionHandler` hoặc `AuthenticatedUser`. |
| 403 | `ACCESS_DENIED` từ method security hoặc policy mặc định. `EMAIL_NOT_VERIFIED` từ bootstrap. |
| 404 | `NOT_FOUND` từ MVC resource handling, `ATTEMPT_NOT_FOUND` từ practice, `ACCOUNT_NOT_FOUND` từ internal lookup và admin account/IdP. |
| 405 | `METHOD_NOT_ALLOWED` từ `GlobalExceptionHandler` khi MVC phân giải sai method. |
| 409 | `ATTEMPT_ACTIVE_EXISTS` tại practice, `ACCOUNT_LINK_REQUIRED` khi bootstrap/role mutation cần link, `ADMIN_SELF_CHANGE` khi tự khóa hoặc tự gỡ role ADMIN, `ROLE_INHERITED` khi role cần gỡ đến từ group hay role khác. |
| 500 / 503 | `INTERNAL_ERROR` khi exception ngoài dự kiến. `SERVICE_UNAVAILABLE` khi lớp xác thực hoặc identity nhận diện dependency không sẵn sàng. |

`ErrorCode` còn khai báo các mã **Planned** cho endpoint hoặc handler chưa được nối trong checkout, gồm `ATTEMPT_NOT_EDITABLE`, `ATTEMPT_ALREADY_SUBMITTED`, `ATTEMPT_DEADLINE_PASSED`, `STALE_VERSION`, `VERSION_NOT_PUBLISHED`, `VERSION_IMMUTABLE`, `RESPONSE_SCHEMA_INVALID` và `UNSUPPORTED_SCHEMA_VERSION`. `RATE_LIMITED` (429, kèm `Retry-After`) do API gateway trả, không phải service. Sự tồn tại của enum không chứng minh có HTTP response tương ứng. Ví dụ lỗi version event hiện đi qua consumer DLQ.

### Đối chiếu contract với implementation

| Mức | Khác biệt | Nguồn để đối chiếu |
|---|---|---|
| P2 | Mô tả đăng ký nói gửi email xác minh. Runtime tạo dữ liệu và outbox, notification chưa có mail consumer. | `nitrogen-api.yaml` operation `registerUser`, `UserRegistrationService.appendEvents`, `ReplicaTopologyConfig`. |
| P2 | Contract practice nói owner là token subject. Controller lấy business UUID từ resolved principal. Contract mô tả `201` tạo mới nhưng key replay vẫn trả `201` với resource cũ. | `StartPracticeAttemptRequest` schema, `PracticeAttemptController.start`, `PracticeAttemptService.findExistingIdempotentAttempt`. |
| P2 | Internal OpenAPI thiếu `400` cho parameter binding và `503` cho lỗi dependency lúc xác thực. Các lỗi declared hiện chủ yếu có description, thiếu schema `ProblemDetail` tương ứng. | `learner-internal-api.yaml`, `InternalAccountController`, `GlobalExceptionHandler.handleInvalidParameter`, `ProblemAuthenticationEntryPoint`. |
| P2 | AccountStatus page có thể trả cursor khác null khi trang cuối có đúng `limit` item. Client phải tiếp tục đến trang trả cursor null, có thể là trang rỗng. | `AccountStateService.page`, mô tả `nextCursor` trong `learner-internal-api.yaml`. |
| P2 | Mã lỗi learner internal có 404 riêng, nhưng `LearnerAccountClient.call` nhận biết `ACCOUNT_NOT_FOUND` bằng substring trong body. | `LearnerAccountClient.call`, `AccountStateService.lookup`. Nên parse đúng trường `errorCode` và kiểm contract 404. |
| P3 | `X-Correlation-ID` được gắn ở filter cho cả request thành công và lỗi, trong khi contract chỉ khai báo header cho một số lỗi. | `CorrelationIdFilter`, OpenAPI components/headers và responses. |
| P3 | Một số DTO có `@NotBlank` mà schema mới đặt `maxLength`. Bootstrap kiểm cả email present và verified. | `RegisterUserRequest`, `VerifyEmailRequest`, `ProfileBootstrapService.findOrProvision`. |
| P3 | Parser event chấp nhận status không rỗng và field lạ. Schema v1 dùng enum hiện hành và `additionalProperties: false`. | `UserEventParser` và hai core JSON Schema. |

Hai hợp đồng hiện tại bao phủ 14 operation auth, profile, practice, quản trị tài khoản và account nội bộ. So sánh ở đây dựa trên source, DTO và test fixtures.
