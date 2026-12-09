---
layout: default
permalink: /developer/development-process.html
title: "Quy trình phát triển"
last_reviewed: 2026-12-09
lang: vi
ref: developer/development-process
---

# Quy trình phát triển

Trang này mô tả đường đi của một thay đổi, từ task trên Jira tới nhánh `main`. Quy ước đặt tên nhánh và commit lấy từ lịch sử Git của repository; danh sách job lấy từ `.github/workflows/`.

```mermaid
flowchart LR
    Jira[Task NIT-xxx] --> Feature[feat/nit-xxx-mo-ta]
    Feature --> Local[Test local + tự review]
    Local --> PR[PR feature → dev]
    PR --> CI[CI + review]
    CI --> Dev[Squash merge vào dev]
    Dev --> Release[PR dev → main]
    Release --> Main[Merge main]
    Main --> Image[Build image + Trivy + GHCR]
```

## Nhận task

Mỗi thay đổi bắt đầu từ một task trên Jira (space `NIT`). Task cần đủ thông tin để làm mà không phải đoán: mô tả, tiêu chí hoàn thành, service bị ảnh hưởng và task phụ thuộc. Nếu thiếu, bổ sung trên Jira trước khi viết code. Chuyển task sang **In Progress** khi bắt đầu.

## Tạo nhánh

Bắt đầu từ `dev` mới nhất, khi working tree sạch:

```bash
git switch dev
git pull --ff-only origin dev
git switch -c feat/nit-xxx-mo-ta-ngan
```

| Tiền tố | Dùng khi | Ví dụ trong repo |
|---|---|---|
| `feat/` | Tính năng hoặc thay đổi hành vi | `feat/nit-70-outbox-publisher` |
| `fix/` | Sửa lỗi | |
| `refactor/` | Đổi cấu trúc, không đổi hành vi | `refactor/microservice-repo-layout` |
| `docs/` | Chỉ sửa tài liệu | `docs/design-site-update` |
| `chore/`, `ci/`, `build/` | Công cụ, pipeline, dependency | |

Tên nhánh viết thường, có Jira key khi nhánh gắn với một task, phần mô tả ngắn và nối bằng dấu gạch ngang.

## Commit

Commit theo dạng `NIT-xxx type(scope): mô tả`, ví dụ `NIT-70 feat(platform): publish outbox events with leases`. Đặt Jira key ở đầu để Jira nhận diện commit.

- `type` theo Conventional Commits: `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`.
- `scope` là module hoặc thư viện bị thay đổi, ví dụ `identity`, `practice`, `platform`.
- Mô tả ở thể mệnh lệnh, nói thay đổi làm gì, không nói đã sửa file nào.

Chỉ stage file của task và đọc lại `git diff --cached` trước khi commit. Không commit `.env.local`, secret, thư mục `target/` hay file cấu hình IDE cá nhân.

## Kiểm tra trước khi mở PR

Chạy các lệnh trong [kiểm thử và phát hành]({{ '/developer/testing-and-release.html' | relative_url }}), rồi tự review theo [review checklist]({{ '/developer/guidelines/review-checklist.html' | relative_url }}). Nếu thay đổi chạm API, event, cấu hình, command hoặc quy trình vận hành, sửa tài liệu (cả hai ngôn ngữ) và contract trong cùng PR.

## Pull request

PR đi vào `dev`. Tiêu chí:

- **Tiêu đề** cùng dạng với commit: `NIT-xxx type(scope): mô tả`.
- **Mô tả** gồm link task Jira, thay đổi chính, cách đã kiểm tra (lệnh đã chạy, request mẫu) và phần tài liệu đã sửa.
- **Checklist** chỉ đánh dấu khi đã có kết quả thật, không đánh dấu trước.
- **Kích thước** vừa đủ để review trong một lần. Tách PR khi một thay đổi gồm nhiều mục tiêu độc lập.

Merge bằng squash để mỗi task là một commit trên `dev`. Sau khi merge, chuyển task Jira sang **Done** và xoá nhánh feature; giữ lại `dev` và `main`.

## CI phải xanh

Workflow **Backend CI** chạy trên PR vào `dev`/`main`, push lên `dev`/`main` và khi kích hoạt thủ công:

| Job | Kiểm tra |
|---|---|
| `backend-format` | Spotless và phân tích tĩnh |
| `backend-unit-test` | Unit test |
| `backend-architecture-test` | Spring Modulith và ArchUnit |
| `backend-integration-test` | Integration test với Testcontainers |
| `backend-observability-test` | Observability contract test |
| `backend-migration-test` | Flyway trên PostgreSQL trống |
| `backend-build` | Đóng gói JAR và SBOM từng service |
| `backend-coverage` | Toàn bộ test và ngưỡng JaCoCo (`./mvnw verify`) |
| `backend-sonar` | SonarQube Cloud, chỉ cho PR vào `main` và push `main` (giới hạn gói Free) |

Workflow **Documentation** chạy khi `documentation/`, `README.md` hoặc chính workflow thay đổi; workflow này kiểm tra sidebar, permalink, liên kết, bản dịch và build Jekyll. Workflow container (`publish-image.yml`) build và scan image trên PR; chỉ publish lên GHCR sau khi Backend CI thành công trên `main`, từ tag `v*.*.*` hoặc khi chạy thủ công.

## Release

Khi `dev` đủ cho một bản phát hành, tạo PR `dev → main`. Sau khi merge, workflow container có thể publish image theo SHA vào `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`. Publish image không có nghĩa là đã triển khai: production còn cần migration riêng, secret runtime, rollout và kiểm tra health. Luồng tag hoặc chạy thủ công không tự bảo đảm commit đã qua Backend CI, nên chỉ release commit đã được xác minh.

## Definition of Done

Một task chỉ chuyển sang **Done** khi:

1. Code và test (unit; Testcontainers khi chạm database hoặc broker) xanh trong CI.
2. Spring Modulith và ArchUnit xanh.
3. Contract OpenAPI hoặc JSON Schema đã cập nhật nếu đổi API hoặc event, kèm dòng trong `contracts/CHANGELOG.md`.
4. Migration là file mới; không sửa migration đã chạy.
5. Tài liệu (tiếng Việt và tiếng Anh) và ADR đã cập nhật nếu đổi hành vi, cấu hình hoặc quyết định.
6. Đã tự review theo review checklist và có cách kiểm tra thủ công.

## Thêm module mới

Khai báo `@ApplicationModule` và `allowedDependencies`, công bố package bằng `@NamedInterface`, bổ sung migration dưới thư mục của module và test kiến trúc tương ứng. Cập nhật bảng ownership trong [module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}). Nếu module thuộc service mới hoặc đổi ranh giới service, viết ADR trước theo [quyết định kiến trúc]({{ '/developer/decisions/index.html' | relative_url }}).
