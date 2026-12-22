---
layout: default
permalink: /developer/decisions/index.html
title: "Quyết định kiến trúc (ADR)"
last_reviewed: 2026-12-09
lang: vi
ref: developer/decisions/index
---

# Quyết định kiến trúc (ADR)

ADR (Architecture Decision Record) ghi lại một quyết định kiến trúc: bối cảnh lúc quyết định, lựa chọn đã chọn và hệ quả. Code cho biết hệ thống đang làm gì; ADR cho biết vì sao chọn cách đó và điều kiện nào thì phải xem lại.

## Danh sách

| ADR | Quyết định | Trạng thái |
|---|---|---|
| 0001 | Ranh giới modular monolith | Đã gỡ. Hệ thống không còn là một ứng dụng; các quy tắc module còn giá trị nằm trong [module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}). Bản cũ xem trong lịch sử Git (`docs/adr/0001-modular-monolith-boundaries.md`). |
| [0002]({{ '/developer/decisions/0002-cross-module-references.html' | relative_url }}) | Tham chiếu giữa module bằng UUID, không dùng association JPA | Accepted |
| [0003]({{ '/developer/decisions/0003-transaction-and-outbox-boundaries.html' | relative_url }}) | Không gọi hệ thống ngoài trong transaction; event đi qua outbox | Accepted |
| [0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}) | Tách thành các service: learner, authoring, delivery, notification | Accepted |
| [0005]({{ '/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}) | Xác thực danh tính và thu hồi quyền | Accepted |

Số ADR không dùng lại, kể cả khi ADR đã bị gỡ.

## Khi nào cần ADR

Viết ADR khi thay đổi khó đảo ngược hoặc ảnh hưởng nhiều module:

- thêm, gộp hoặc tách service, hoặc chuyển module sang service khác;
- đổi cách các service giao tiếp (HTTP, event, broker);
- đổi cách xác thực, phân quyền hoặc nơi giữ dữ liệu cá nhân;
- thêm thành phần hạ tầng mới (database, cache, broker, identity provider);
- nới một quy tắc trong ADR hiện có.

Lựa chọn thư viện nhỏ, cách đặt tên hay refactor trong một module không cần ADR; ghi trong mô tả PR.

## Quy trình

1. Tạo file `documentation/docs/vi/developer/decisions/NNNN-ten-ngan.md` và bản tiếng Anh `documentation/docs/en/developer/decisions/NNNN-ten-ngan.md` với số tiếp theo và trạng thái **Proposed**.
2. Thêm trang vào `documentation/_data/sidebar_developer.yml`, `sidebar_developer_en.yml` và vào bảng trên của cả hai bản.
3. Mở PR riêng cho ADR, hoặc gộp với PR đầu tiên áp dụng quyết định.
4. Khi merge, đổi trạng thái thành **Accepted**. Khi có quyết định mới thay thế, đổi thành **Superseded by NNNN** và giữ file; chỉ gỡ khi nội dung không còn giá trị tra cứu.

## Mẫu

```markdown
---
layout: default
permalink: /developer/decisions/NNNN-ten-ngan.html
title: "NNNN Tên quyết định"
lang: vi
ref: developer/decisions/NNNN-ten-ngan
---

# NNNN Tên quyết định

## Trạng thái

Proposed | Accepted | Superseded by NNNN

## Bối cảnh

Vấn đề, ràng buộc và số liệu lúc quyết định.

## Quyết định

Lựa chọn đã chọn, viết thành quy tắc kiểm tra được.

## Hệ quả

Được gì, mất gì, việc phải làm tiếp và điều kiện để xem lại quyết định.
```
