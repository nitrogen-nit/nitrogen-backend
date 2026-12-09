---
permalink: /developer/guidelines/coding-conventions.html
layout: default
title: "Quy ước viết code"
lang: vi
ref: developer/guidelines/coding-conventions
---

# Quy ước viết code

Các quy ước này áp dụng bên trong từng service trong bốn service. API của module là facade Java trong cùng một JVM. Gọi giữa các service dùng HTTP hoặc event có version; các service không phụ thuộc nhau dưới dạng Maven module.

## Ranh giới service

- Mỗi service sở hữu database, lịch sử Flyway, image và cấu hình ứng dụng của mình.
- Thư viện dùng chung nằm trong `libs/` và không bao giờ phụ thuộc vào code của service.
- Tham chiếu giữa service dùng ID hoặc contract, không dùng SQL join, khoá ngoại hay entity nghiệp vụ dùng chung.
- Bảng outbox và chống trùng của `integration` nằm trong database của từng service, không nằm trong database dùng chung.

## Java và Spring

- Dùng access modifier hẹp nhất có thể. Ưu tiên package-private cho class hiện thực.
- Dùng constructor injection.
- Không dùng field injection.
- Không dùng `@Lazy` hay `ObjectProvider` để che vòng phụ thuộc.
- Facade API của module nằm trong `api`, implement `ModuleApi`, gắn `@Controller` + `@Profile("core")`, và đa số có `@Lazy`. Facade còn là khung thì ném `UnsupportedOperationException("TODO: ...")` và giữ TODO trong Javadoc cho tới khi có service thật phía sau.
- Tên class và method mô tả ý định nghiệp vụ, không mô tả đường ống kỹ thuật.
- Hằng số dùng `SCREAMING_SNAKE_CASE`.
- Trường logger khai báo tay đặt tên `log`.
- Mỗi method tập trung vào một trách nhiệm.
- Không lặp logic nghiệp vụ giữa các module; công bố API của module thay vì sao chép.
- Không hard-code đường dẫn phụ thuộc hệ điều hành.

## Bố cục module

Mọi module nghiệp vụ dùng cùng các package con:

| Package | Nội dung | Module khác thấy được |
|---|---|---|
| `api` | Facade (`*Api`) cho module khác | Có |
| `dto` | Record bất biến dùng bởi `api` và REST | Có |
| `events` | Kiểu event được publish, khi có | Có |
| `domain` | Entity JPA và enum | Không |
| `repository` | Repository Spring Data và `*RepositoryImpl` | Không |
| `service` | Use case và ranh giới transaction | Không |
| `web` | Class `@RestController` | Không |

Phụ thuộc trong một module chỉ đi một chiều: `web → service → repository → domain`. `api` không được phụ thuộc vào `web`.

## Persistence

- Entity JPA nằm trong `domain`.
- Repository nằm trong `repository`.
- Chỉ dùng `EntityManager` trong repository tuỳ biến đặt tên `*RepositoryImpl`.
- Association mặc định `LAZY`. Không dùng `EAGER` để che `LazyInitializationException`.
- Cấm association đối tượng giữa các module. Lưu tham chiếu UUID và chỉ dùng `api` trong cùng service; giữa các service dùng contract truyền tải hoặc projection.
- Đánh dấu tham chiếu database sang module khác bằng `@ModuleReference("<module>")`; kiểu trường phải là `UUID`.
- SQL và JPQL được định dạng để dễ review, không dồn thành một dòng khó đọc.

## Transaction và gọi hệ thống ngoài

- `@Transactional` đặt trong `service`.
- Mọi `@Service` khai báo ranh giới transaction: `@Transactional` trên class hoặc trên ít nhất một method public.
- Controller, repository, DTO, entity, class cấu hình và event handler không sở hữu ranh giới transaction, trừ khi một ADR phê duyệt ngoại lệ cụ thể.
- Không gọi HTTP client, RabbitMQ, S3 hay MinIO trong transaction database.
- Dùng outbox cho việc cần publish sau commit và không được mất.

## REST và contract

- Controller mỏng: validate, chuyển cho phân quyền, gọi service, map kết quả.
- Request và response là DTO.
- Query parameter được khai báo tường minh.
- Thay đổi API công khai được kiểm soát qua OpenAPI và JSON Schema trong `contracts/`.

## Kiểm soát

- Spotless xử lý khoảng trắng và ký tự xuống dòng.
- SpotBugs bắt lỗi bytecode có độ tin cậy cao.
- ArchUnit và Spring Modulith kiểm ranh giới, quyền sở hữu transaction và repository, chữ ký REST chỉ dùng DTO, và quy tắc persistence.
- JaCoCo làm `verify` thất bại khi coverage dưới 80% dòng và 70% nhánh (loại trừ `*Application*`, `*Config*`, `api/` và `dto/`).
- CI (`.github/workflows/ci.yml`) chạy các job format, unit, architecture, integration, observability, migration, build, coverage và Sonar.
