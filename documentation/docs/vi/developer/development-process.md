---
layout: default
permalink: /developer/development-process.html
title: "Quy trình phát triển"
last_reviewed: 2026-12-21
lang: vi
ref: developer/development-process
---

# Quy trình phát triển

Hướng dẫn dành cho người đóng góp vào Nitrogen: từ việc đề xuất thay đổi đến kiểm thử, review và phát hành. Bắt đầu với [Setup local]({{ '/developer/setup.html' | relative_url }}) và [Quy ước viết code]({{ '/developer/guidelines/coding-conventions.html' | relative_url }}).

## Chuẩn bị thay đổi

1. Xác định vấn đề, mục tiêu, hành vi mong muốn, phạm vi service và các phụ thuộc. Với tính năng mới hoặc thay đổi lớn, thảo luận qua GitHub Issue/Discussion trước khi triển khai.
2. Tìm các API/event contracts, migration và quyết định kiến trúc có liên quan; tránh tạo dependency giữa các service.
3. Với thay đổi kiến trúc khó đảo ngược, đề xuất [ADR]({{ '/developer/decisions/index.html' | relative_url }}).

## Branch và commit

Đồng bộ nhánh tích hợp `dev` rồi tạo branch chuyên biệt:

```bash
git switch dev
git pull --ff-only origin dev
git switch -c feat/short-description
```

| Prefix | Mục đích |
|---|---|
| `feat/` | Tính năng |
| `fix/` | Sửa lỗi |
| `refactor/` | Tái cấu trúc, không đổi hành vi |
| `docs/` | Tài liệu |
| `test/` | Kiểm thử |
| `build/`, `ci/`, `chore/` | Build, pipeline, bảo trì |

Dùng [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), ví dụ `feat(identity): validate external account mapping` hoặc `docs(developer): explain local OIDC setup`. Nếu thay đổi liên quan đến issue, tham chiếu issue **trong PR**; tài liệu hướng dẫn không phụ thuộc vào issue tracker.

```bash
git status --short
git add path/to/changed-file
git diff --cached --check
git diff --cached
git commit -m "feat(identity): validate external account mapping"
```

Không commit credentials, `.env.local`, token, private key, `target/` hoặc tệp IDE cá nhân.

## Triển khai và kiểm thử

- Giữ ranh giới module/service trong [kiến trúc]({{ '/developer/architecture/overview.html' | relative_url }}). Database mỗi service là độc lập; giao tiếp bằng HTTP hoặc messaging.
- Khi thay đổi schema, tạo **Flyway migration mới**; không sửa migration đã áp dụng. Thử cả database mới và nâng cấp từ schema cũ khi liên quan dữ liệu.
- Khi thay đổi API/event, cập nhật OpenAPI/JSON Schema trong `contracts/`, fixtures và `contracts/CHANGELOG.md`.
- Thêm unit/integration/architecture tests; sử dụng Testcontainers với PostgreSQL/RabbitMQ khi cần kiểm thử thực tế.
- Nếu thay đổi contract, cấu hình hoặc hành vi công khai, cập nhật tài liệu **tiếng Việt và tiếng Anh** cùng thay đổi.

Chạy các kiểm tra phù hợp từ [Kiểm thử và phát hành]({{ '/developer/testing-and-release.html' | relative_url }}) và tự review bằng [Review checklist]({{ '/developer/guidelines/review-checklist.html' | relative_url }}).

## Pull request và review

Theo luồng đóng góp mặc định, tạo PR **feature → `dev`**. PR cần có mô tả vấn đề, giải pháp, ảnh hưởng tới API/schema/event, hướng dẫn tái hiện, kết quả kiểm thử và thay đổi tài liệu. Giữ PR nhỏ, không trộn refactor không liên quan. Chỉ squash/merge sau khi các kiểm tra bắt buộc thành công và review hoàn tất.

**Đối với người bảo trì:** tài liệu độc lập có thể được push trực tiếp lên `main` khi được phép theo repository rules và đã chạy kiểm tra tài liệu. Đây không phải ngoại lệ cho code bảo mật, migration hoặc thay đổi nghiệp vụ; contributor bên ngoài nên dùng PR.

## CI/CD

Nguồn cấu hình: `.github/workflows/ci.yml`, `.github/workflows/documentation.yml` và `.github/workflows/publish-image.yml`.

| Workflow/job | Chức năng |
|---|---|
| Backend CI — `changes` | Xác định Maven module bị ảnh hưởng |
| `libs` | Verify, Spotless, SpotBugs cho thư viện bị ảnh hưởng |
| `service (<name>)` | Tests, coverage, kiểm tra observability, JAR và SBOM của service |
| `repo-checks` | Kiểm tra Spotless tại root |
| `sonar`, `sonar-libs` | SonarQube theo điều kiện và module |
| `ci-result` | Tổng hợp kết quả pipeline |
| Documentation | Kiểm tra cấu trúc tài liệu, liên kết, bản dịch và build Jekyll; triển khai Pages từ `main` |
| Backend Container | Build image, publish GHCR khi điều kiện cho phép và cập nhật GitOps manifest DEV theo cấu hình |

Backend CI chạy trên PR/push vào `dev` và `main` hoặc chạy thủ công. Sonar chỉ chạy khi điều kiện workflow thỏa mãn (ví dụ push `main` hoặc PR vào `main` từ cùng repository). Job bị bỏ qua vì module không thay đổi là bình thường. Việc commit/push thành công **không** chứng minh CI đã pass; kiểm tra kết quả GitHub Actions.

## Release

Khi nhánh `dev` đạt yêu cầu, người bảo trì tạo PR **`dev` → `main`**, review và kiểm tra CI. Image được định danh theo SHA (`ghcr.io/nitrogen-nit/nitrogen-backend/<service>:sha-<commit>`); tag phiên bản có thể thêm nhãn `v*.*.*`.

Publish image **không đồng nghĩa** triển khai môi trường sản xuất. Một bản release cần migration, secrets, rollout, health check và giám sát sau triển khai. Không coi tag/manual build là bằng chứng đã vượt qua mọi quality gate.

## Definition of Done

Một thay đổi được coi là hoàn tất khi kiểm thử liên quan thành công; boundary/architecture constraints không bị vi phạm; migration và contracts được cập nhật; tài liệu song ngữ phản ánh hành vi đã phát hành; PR được review; và có cách tái hiện/kiểm chứng rõ ràng.

### Kiểm tra tài liệu

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Bảo đảm bảng Markdown có dòng trống phía trước, các đường dẫn `permalink`, sidebar và Mermaid hợp lệ. Chạy workflow Documentation để xác minh Jekyll build; xem thêm [Hướng dẫn viết tài liệu]({{ '/developer/guidelines/documentation.html' | relative_url }}).
