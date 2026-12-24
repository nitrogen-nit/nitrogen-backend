# Nitrogen Backend

[English](README.en.md) · **Tiếng Việt**

Server của nền tảng học và luyện thi Hoá học THPT. Repository Maven multi-module hiện có **learner, authoring, delivery và notification** (xem ADR 0004), mỗi service là một ứng dụng Spring Boot với database riêng. Cấu hình Compose local có Keycloak để đăng nhập và phát token.

[Tài liệu](documentation/index.md) · [Kiến trúc](documentation/docs/vi/developer/architecture/overview.md) · [Setup local/IntelliJ](documentation/docs/vi/developer/setup.md) · [Quy trình phát triển](documentation/docs/vi/developer/development-process.md) · [CI](.github/workflows/ci.yml)

## Service hiện có

| Service | Web / worker | Database local | Phạm vi |
|---|---|---|---|
| learner | 8081 / 9081 | learner_db | Tài khoản/hồ sơ, audit/security event, progress, flashcard |
| authoring | 8082 / 9082 | authoring_db | Curriculum, chemistry, content, assessment, examination, simulation |
| delivery | 8083 / 9083 | delivery_db | Luyện tập: attempt, câu trả lời và dữ liệu chấm |
| notification | 8084 / 9084 | notification_db | Đọc event tài khoản để duy trì bản sao tài khoản local |

Sau khi đăng nhập qua Keycloak, web client gọi `GET /api/v1/me` trên learner để tạo hoặc đọc hồ sơ. Delivery cung cấp API tạo và tra cứu lượt luyện tập cho chủ sở hữu. Learner có API quản trị tài khoản và job đồng bộ trạng thái với Keycloak. Authoring lưu chương trình học và kiểm tra cấu trúc cây chương trình. Xem [xác thực và phân quyền](documentation/docs/vi/developer/security/authentication-and-authorization.md) để biết cách kiểm tra token và trạng thái tài khoản.

## Cấu trúc

```text
nitrogen-backend/
├── pom.xml                        # Parent/aggregator
├── libs/
│   ├── nitrogen-common/
│   ├── nitrogen-platform/         # Cấu hình chung, integration/outbox, security
│   ├── nitrogen-account-replica/  # Bản sao tài khoản của learner (module replica)
│   └── nitrogen-test-support/
├── services/
│   ├── learner/
│   ├── authoring/
│   ├── delivery/
│   └── notification/
├── contracts/                     # OpenAPI và JSON Schema
├── documentation/
│   ├── docs/vi/                   # Bản tiếng Việt: about/, developer/, admin/
│   ├── docs/en/                   # Bản tiếng Anh, cùng cấu trúc
│   ├── _data/sidebar_*.yml        # Điều hướng theo người đọc và ngôn ngữ
│   └── README.md                  # Build và bảo trì website
├── scripts/                       # Local workflow và PostgreSQL init
├── compose.local.yml
└── Dockerfile                     # --build-arg SERVICE=<service>; CI dùng --target prebuilt
```

Java 21, Spring Boot 4.1.1, Maven Wrapper, PostgreSQL, Flyway và RabbitMQ. Spring Modulith/ArchUnit kiểm ranh giới module bên trong từng service. Mỗi database có integration/outbox riêng từ thư viện platform; không có dependency Maven giữa service.

## Chạy và kiểm thử

Sau khi cấu hình môi trường theo [setup](documentation/docs/vi/developer/setup.md):

```bash
# Khởi động PostgreSQL, RabbitMQ, các service backend và worker nhận event tài khoản.
./scripts/local-up.sh

# Hoặc chạy một service trên máy, khi hạ tầng đã sẵn sàng và cổng không bị chiếm.
./scripts/run-web-dev.sh delivery

# Test không cần Docker.
./mvnw test -Pno-docker
```

Không chạy hai cách trên đồng thời cho cùng service/cổng. Xem [kiểm thử và phát hành](documentation/docs/vi/developer/testing-and-release.md) cho full verify/coverage, và [troubleshooting](documentation/docs/vi/admin/troubleshooting.md) khi cần xử lý lỗi.

## Tài liệu và contract

- [Service/module ownership](documentation/docs/vi/developer/architecture/module-ownership.md)
- [Coding conventions](documentation/docs/vi/developer/guidelines/coding-conventions.md) và [review checklist](documentation/docs/vi/developer/guidelines/review-checklist.md)
- [Quyết định kiến trúc (ADR)](documentation/docs/vi/developer/decisions/index.md), trong đó [ADR 0004](documentation/docs/vi/developer/decisions/0004-microservice-split.md) là quyết định tách các service
- [Module practice (delivery)](documentation/docs/vi/developer/services/practice.md) và [thuật ngữ](documentation/docs/vi/developer/glossary.md)
- [Environment/secrets](documentation/docs/vi/admin/environment-and-secrets.md) và [observability](documentation/docs/vi/admin/observability.md)
- [OpenAPI công khai](contracts/openapi/nitrogen-api.yaml), [OpenAPI nội bộ của learner](contracts/openapi/learner-internal-api.yaml), [JSON Schema](contracts/json-schema/), [contract changelog](contracts/CHANGELOG.md)

Cập nhật tài liệu cùng PR với code. Trạng thái triển khai được đối chiếu với services/, libs/, migration và test của nhánh hiện tại.

Tài liệu được tổ chức theo người đọc, tham khảo Artemis, và có hai bản tiếng Việt và tiếng Anh. Xem [cách build website](documentation/README.md) và [quy định viết tài liệu](documentation/docs/vi/developer/guidelines/documentation.md).

### Đọc thiết kế cùng mã nguồn

| Tài liệu kỹ thuật | Source trong checkout |
|---|---|
| [Request lifecycle và security](documentation/docs/vi/developer/security/authentication-and-authorization.md) | [SecurityConfig](libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/SecurityConfig.java), [JWT converter](libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/NitrogenJwtAuthenticationConverter.java) |
| [Identity và provisioning](documentation/docs/vi/developer/services/identity.md) | [MeController](services/learner/src/main/java/vn/nitrogen/identity/web/MeController.java), [ProfileBootstrapService](services/learner/src/main/java/vn/nitrogen/identity/service/ProfileBootstrapService.java), [InternalAccountController](services/learner/src/main/java/vn/nitrogen/identity/web/InternalAccountController.java), [AdminUserService](services/learner/src/main/java/vn/nitrogen/identity/service/AdminUserService.java) |
| [Messaging và account projection](documentation/docs/vi/developer/architecture/messaging.md) | [OutboxPublisher](libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/outbox/OutboxPublisher.java), [UserEventListener](libs/nitrogen-account-replica/src/main/java/vn/nitrogen/replica/messaging/UserEventListener.java), [KnownUserAccountResolver](libs/nitrogen-account-replica/src/main/java/vn/nitrogen/replica/service/KnownUserAccountResolver.java) |
| [Practice](documentation/docs/vi/developer/services/practice.md) | [PracticeAttemptController](services/delivery/src/main/java/vn/nitrogen/practice/web/PracticeAttemptController.java), [PracticeAttemptService](services/delivery/src/main/java/vn/nitrogen/practice/service/PracticeAttemptService.java), [PracticeAttemptAccessPolicy](services/delivery/src/main/java/vn/nitrogen/practice/service/PracticeAttemptAccessPolicy.java) |
| [Thiết kế module và ER diagram](documentation/docs/vi/developer/architecture/module-ownership.md) | [CurriculumNodeService](services/authoring/src/main/java/vn/nitrogen/curriculum/service/CurriculumNodeService.java), [learner migrations](services/learner/src/main/resources/db/migration/), [authoring migrations](services/authoring/src/main/resources/db/migration/), [delivery migrations](services/delivery/src/main/resources/db/migration/), [notification migrations](services/notification/src/main/resources/db/migration/) |
