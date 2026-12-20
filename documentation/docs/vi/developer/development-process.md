---
layout: default
permalink: /developer/development-process.html
title: "Quy trình phát triển"
last_reviewed: 2026-12-21
lang: vi
ref: developer/development-process
---

# Quy trình phát triển

Trang này mô tả đường đi của một thay đổi, từ task trên Jira tới nhánh `main`. Quy ước đặt tên nhánh và commit lấy từ lịch sử Git của repository; danh sách job lấy từ `.github/workflows/`.

```mermaid
sequenceDiagram
    participant D as Developer
    participant G as GitHub
    participant C as CI
    participant R as GHCR
    D->>G: PR feature → dev
    G->>C: Chạy kiểm tra
    C-->>G: Kết quả CI
    D->>G: PR dev → main
    G->>C: Build + Trivy
    C->>R: Đẩy image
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

Nguồn sự thật là các file workflow trong `.github/workflows/`. **Các tên dưới đây là job thực tế**, không phải danh sách job cũ `backend-*`. Workflow **Backend CI** (`ci.yml`) chạy khi PR vào `dev` hoặc `main`, push lên hai nhánh này, hoặc `workflow_dispatch`.

| Job thực tế | Trách nhiệm |
|---|---|
| `changes` | Chạy `scripts/ci/affected-modules.sh` để xác định những service và library bị ảnh hưởng. |
| `libs` | Nếu thư viện thay đổi: `./mvnw -pl "<libs>" -am verify spotless:check spotbugs:check`, upload reports. |
| `service (learner/authoring/delivery/notification)` | Matrix cho service bị ảnh hưởng: build dependency, `spotless:check`, `spotbugs:check`, `verify` (tests/coverage theo Maven), observability tests; xuất JAR và SBOM. |
| `repo-checks` | Chạy kiểm tra định dạng tại root: `./mvnw -N spotless:check`. |
| `sonar (service)` | Phân tích SonarQube cho service theo điều kiện: push `main`, PR vào `main` từ cùng repo hoặc chạy thủ công trên `main`, sau khi `service` thành công. |
| `sonar-libs` | Phân tích SonarQube cho library theo điều kiện tương tự, khi `libs` thành công. |
| `ci-result` | Tổng hợp trạng thái của các job để báo kết quả workflow. |

**Không tồn tại** các job độc lập `backend-format`, `backend-unit-test`, `backend-architecture-test`, `backend-integration-test`, `backend-observability-test`, `backend-migration-test`, `backend-build`, `backend-coverage`, hay `backend-sonar` trong workflow hiện tại. Các bước tương ứng nằm trong job `libs`/`service` và Maven lifecycle; không được mặc định mỗi bước có một check riêng. Job bị `skipped` do không có module thay đổi không phải lỗi.

**Documentation** (`documentation.yml`) chạy trên PR/push vào `dev`/`main` khi `documentation/**`, `README.md` hoặc workflow tài liệu thay đổi; chạy unit tests cho checker, kiểm sidebar/page/redirect, build Jekyll. Chỉ deploy GitHub Pages khi chạy ngoài PR trên `main` và build thành công.

**Backend Container** (`publish-image.yml`) chạy trên PR vào `dev`/`main`, khi Backend CI hoàn thành trên `main`, với tag `v*.*.*` hoặc chạy thủ công. Job `changes` chọn service; `backend-container (service)` build JAR + SBOM, build image và **chỉ push GHCR khi event không phải PR**. Event `workflow_run` chỉ được build/publish khi CI có kết luận `success`; đường tag và thủ công phải được kiểm tra riêng. Job `deploy-dev` có điều kiện: với build thành công từ push/dispatch `main`, cập nhật digest image trong repository GitOps khi có credentials phù hợp; đây không phải tự động triển khai production. Job `container-result` tổng hợp trạng thái.

**Không đánh dấu CI xanh dựa vào việc push/commit thành công.** Kiểm tra kết quả run thực tế trong GitHub Actions, đặc biệt `ci-result`, `Documentation / build` và `Backend Container` khi cần phát hành.

## Release

Theo chính sách phát triển, code thay đổi qua PR feature → `dev` → `main`; tài liệu độc lập có thể commit trực tiếp `main` theo ngoại lệ phía dưới. Khi `dev` sẵn sàng, tạo PR `dev → main`, kiểm tra CI rồi merge. `Backend Container` có thể tạo image bất biến `sha-<git SHA>` tại `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`; tag release có thể thêm `v*.*.*`.

Phát hành image **không đồng nghĩa deployment**. Kiểm tra manifest GitOps DEV được cập nhật đúng phiên bản khi điều kiện workflow thỏa mãn; triển khai môi trường khác cần migration DB riêng, secret runtime, rollout, health checks và xác minh độc lập. Không coi workflow tag/manual là bằng chứng CI đã qua nếu không có check tương ứng.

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

## Quy trình task Identity và ngoại lệ cập nhật tài liệu

Theo [ADR 0005]({{ '/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}), thứ tự thực hiện là **NIT-195 → NIT-197 → NIT-198/NIT-177** (API contract/controller và JIT provisioning/outbox triển khai phối hợp). `Keycloak.sub` khác UUID `identity.users.id`; không tự liên kết tài khoản legacy theo email.

1. Đọc **Objective, Functional Requirements, Acceptance Criteria, Dependencies** trên Jira; ghi rõ phần nào đã test local, phần nào cần staging hoặc migration.
2. Nếu thay đổi DB, tạo **Flyway migration mới**; cập nhật API/event schemas và `contracts/CHANGELOG.md` khi contract thay đổi.
3. Test xác thực trên **endpoint thật từ Swagger**, gồm token hợp lệ, không token, token hết hạn, sai audience, thiếu role/scope; phân biệt `401`, `403`, `503`.
4. NIT-197/NIT-177 cần integration tests với PostgreSQL/Testcontainers cho UUID preservation, unique `(iss,sub)`, concurrency, idempotency và transaction outbox.
5. Đính kèm link commit, lệnh test và evidence vào Jira trước khi chuyển Done.

**Ngoại lệ được chủ dự án cho phép:** tài liệu độc lập (`documentation/**`) có thể **commit thẳng `main`** để giảm thao tác. Nhánh feature → `dev` → `main` vẫn là luồng khuyến nghị cho thay đổi code, schema hoặc auth. Đừng áp dụng ngoại lệ để bỏ qua kiểm thử/review thay đổi bảo mật.

```bash
git switch main
git pull --ff-only origin main
git status --short
# Stage chính xác file của task, ví dụ:
git add documentation/docs/vi/developer/setup.md documentation/docs/en/developer/setup.md
git diff --cached --check
git diff --cached
git commit -m "NIT-195 docs(developer): update local setup guidance"
git push origin main
```

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Kiểm tra **dòng trống trước bảng Markdown**, front matter/permalink, hai ngôn ngữ và Mermaid. Đối chiếu kết quả workflow **Documentation** trên GitHub Actions trước khi nghiệm thu.
