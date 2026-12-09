# Nitrogen Backend

[English](README.en.md) · **Tiếng Việt**

Server của nền tảng học và luyện thi Hoá học THPT. Repository Maven multi-module hiện có **identity-service, authoring-service, practice-service và learning-service**, mỗi service là một ứng dụng Spring Boot với database riêng.

[Tài liệu](documentation/index.md) · [Kiến trúc](documentation/docs/vi/developer/architecture/overview.md) · [Setup local/IntelliJ](documentation/docs/vi/developer/setup.md) · [Quy trình phát triển](documentation/docs/vi/developer/development-process.md) · [CI](.github/workflows/ci.yml)

## Service hiện có

| Service | Web / worker | Database local | Phạm vi |
|---|---|---|---|
| identity-service | 8081 / 9081 | nitrogen_identity | Tài khoản, audit/security event |
| authoring-service | 8082 / 9082 | nitrogen_authoring | Curriculum, chemistry, content, assessment, examination, simulation |
| practice-service | 8083 / 9083 | nitrogen_practice | Attempt, câu trả lời và dữ liệu chấm |
| learning-service | 8084 / 9084 | nitrogen_learning | Progress, flashcard |

Đã có đăng ký/xác minh email và API tạo/tra cứu attempt. Nhiều module mới có schema, chưa có code nghiệp vụ. Identity chưa phát access token; role, chính sách token và ownership cần hoàn thiện. Xem [giới hạn bảo mật hiện tại](documentation/docs/vi/developer/security/authentication-and-authorization.md) trước khi tích hợp client.

## Cấu trúc

```text
nitrogen-backend/
├── pom.xml                        # Parent/aggregator
├── libs/
│   ├── nitrogen-common/
│   ├── nitrogen-platform/         # Cấu hình chung, integration/outbox, security
│   └── nitrogen-test-support/
├── services/
│   ├── identity-service/
│   ├── authoring-service/
│   ├── practice-service/
│   └── learning-service/
├── contracts/                     # OpenAPI và JSON Schema
├── documentation/
│   ├── docs/vi/                   # Bản tiếng Việt: about/, developer/, admin/
│   ├── docs/en/                   # Bản tiếng Anh, cùng cấu trúc
│   ├── _data/sidebar_*.yml        # Điều hướng theo người đọc và ngôn ngữ
│   └── README.md                  # Build và bảo trì website
├── scripts/                       # Local workflow và PostgreSQL init
├── compose.local.yml
└── Dockerfile                     # --build-arg SERVICE=<name>-service
```

Java 21, Spring Boot 4.1.1, Maven Wrapper, PostgreSQL, Flyway và RabbitMQ. Spring Modulith/ArchUnit kiểm ranh giới module bên trong từng service. Mỗi database có integration/outbox riêng từ thư viện platform; không có dependency Maven giữa service.

## Chạy và kiểm thử

Sau khi cấu hình môi trường theo [setup](documentation/docs/vi/developer/setup.md):

```bash
# Khởi động hạ tầng và cả bốn service local.
./scripts/local-up.sh

# Hoặc chạy một service trên máy, khi hạ tầng đã sẵn sàng và cổng không bị chiếm.
./scripts/run-web-dev.sh practice-service

# Test không cần Docker.
./mvnw test -Pno-docker
```

Không chạy hai cách trên đồng thời cho cùng service/cổng. Xem [kiểm thử và phát hành](documentation/docs/vi/developer/testing-and-release.md) cho full verify/coverage, và [troubleshooting](documentation/docs/vi/admin/troubleshooting.md) khi cần xử lý lỗi.

## Tài liệu và contract

- [Service/module ownership](documentation/docs/vi/developer/architecture/module-ownership.md)
- [Coding conventions](documentation/docs/vi/developer/guidelines/coding-conventions.md) và [review checklist](documentation/docs/vi/developer/guidelines/review-checklist.md)
- [Quyết định kiến trúc (ADR)](documentation/docs/vi/developer/decisions/index.md), trong đó [ADR 0004](documentation/docs/vi/developer/decisions/0004-microservice-split.md) là quyết định tách bốn service
- [Practice service](documentation/docs/vi/developer/services/practice.md) và [thuật ngữ](documentation/docs/vi/developer/glossary.md)
- [Environment/secrets](documentation/docs/vi/admin/environment-and-secrets.md) và [observability](documentation/docs/vi/admin/observability.md)
- [OpenAPI](contracts/openapi/nitrogen-api.yaml), [JSON Schema](contracts/json-schema/), [contract changelog](contracts/CHANGELOG.md)

Cập nhật tài liệu cùng PR với code. Trạng thái triển khai được đối chiếu với services/, libs/, migration và test của nhánh hiện tại.

Tài liệu được tổ chức theo người đọc, tham khảo Artemis, và có hai bản tiếng Việt và tiếng Anh. Xem [cách build website](documentation/README.md) và [quy định viết tài liệu](documentation/docs/vi/developer/guidelines/documentation.md).
