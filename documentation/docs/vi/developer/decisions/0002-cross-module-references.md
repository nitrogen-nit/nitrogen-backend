---
permalink: /developer/decisions/0002-cross-module-references.html
layout: default
title: "0002 Tham chiếu giữa các module"
lang: vi
ref: developer/decisions/0002-cross-module-references
---

# 0002 Tham chiếu giữa các module

## Trạng thái

Accepted.

## Bối cảnh

Schema của Nitrogen có thể dùng khoá ngoại để giữ toàn vẹn dữ liệu. Association
JPA giữa các module là chuyện khác: chúng cho Hibernate lazy-load, cascade và
dirty-check xuyên qua aggregate của module khác.

Hành vi đó gộp các ranh giới persistence vốn cần được giữ tách bạch.

## Quyết định

Tham chiếu giữa các module trong Java dùng ID, không dùng association đối tượng.

- Lưu ID được tham chiếu dưới dạng `UUID`.
- Đánh dấu tham chiếu database sang module khác bằng `@ModuleReference("<module>")`.
- Chỉ gọi module được tham chiếu qua facade `api` khi hai module cùng service. Giữa các service, dùng hợp đồng HTTP/event hoặc bản sao dữ liệu cục bộ (projection).
- Không map association JPA sang module khác bằng `@ManyToOne`, `@OneToOne`, `@OneToMany`, `@ManyToMany` hay `@ElementCollection`.
- Không giữ trường entity/domain của module khác.

Khoá ngoại database giữa các schema vẫn được phép khi chúng bảo vệ toàn vẹn dữ
liệu và đã được review.

Từ [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}), quy tắc này chỉ áp dụng giữa các
module trong cùng một service. Schema của các service khác nhau nằm ở các database
khác nhau nên không thể có khoá ngoại giữa chúng; khoá cũ
`practice.practice_attempts.user_id → identity.users(id)` đã bị gỡ.

## Hệ quả

Database vẫn nhất quán mà không phải gộp aggregate của các module trong Java.
Service phải tra cứu tường minh qua API của module thay vì dựa vào lazy-loading.

Không thể suy ra an toàn từ tên trường xem nó có trỏ sang module khác hay không.
Annotation `@ModuleReference` giúp quy tắc "chỉ dùng UUID" được kiểm tra chính
xác cho entity viết sau này.

## Phương án đã cân nhắc

- Association JPA giữa các module: tiện, nhưng làm ranh giới transaction và loading không rõ ràng.
- Trường ID thuần không có annotation: ít thủ tục, nhưng công cụ không biết chắc ID nào vượt ranh giới module.
- Không dùng khoá ngoại giữa các schema: quyền sở hữu đơn giản hơn, nhưng toàn vẹn yếu hơn với các quan hệ quan trọng trong cùng một database của service.

## Kiểm soát

- `AbstractModuleEntityTest` chặn tham chiếu JPA/domain giữa các module.
- Trường `@ModuleReference` phải là `UUID`, trỏ tới module có thật và không trỏ ngược về module sở hữu.
- `FlywayMigrationOwnershipTest` yêu cầu tham chiếu giữa các schema phải được duyệt tường minh.
- `ArchitectureRuleFixtureTest` có fixture âm cho association entity giữa các module và tham chiếu không phải UUID.
