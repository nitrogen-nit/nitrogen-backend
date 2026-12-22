---
permalink: /developer/testing-and-release.html
layout: default
title: "Kiểm thử và phát hành"
last_reviewed: 2026-12-21
lang: vi
ref: developer/testing-and-release
---

# Kiểm thử và phát hành

Các lệnh chạy từ gốc nitrogen-backend.

## Kiểm thử và chất lượng code

### Kiểm tra trước khi commit

```bash
# Format và phân tích tĩnh, tương ứng bước format và phân tích tĩnh trong CI.
./mvnw -B --no-transfer-progress -DskipTests compile spotless:check spotbugs:check

# Toàn bộ test, đóng gói và kiểm tra ngưỡng JaCoCo; cần Docker đang chạy.
./mvnw -B --no-transfer-progress clean verify
```

`verify` chạy JaCoCo nhưng không tự gọi `spotless:check`, `spotbugs:check` hoặc `sonar:sonar`; cần các lệnh riêng như trên. `spotless:apply` sửa định dạng file và nên được review trước khi commit.

Chạy nhanh từng nhóm:

```bash
./mvnw test -Punit
./mvnw test -Parchitecture
./mvnw test -Pintegration
./mvnw test -Pmigration

# Bỏ qua test gắn @Tag("docker") khi Docker chưa có.
./mvnw test -Pno-docker
```

Testcontainers tạo container riêng cho kiểm thử, không cần bật stack Compose local. PostgreSQL thật được dùng để kiểm tra JSONB, partial index và constraint. Chạy nhóm test riêng hoặc `no-docker` không thay thế kiểm thử đầy đủ trước merge; `verify -Pno-docker` vẫn kiểm tra coverage và có thể không đạt ngưỡng do bỏ qua integration test.

### Báo cáo

| Báo cáo | Vị trí sau khi chạy thành công |
|---|---|
| Kết quả test | `<module>/target/surefire-reports/` |
| JaCoCo HTML | `<module>/target/site/jacoco/index.html` |
| JaCoCo XML | `<module>/target/site/jacoco/jacoco.xml` |
| Dependency SBOM | `services/<service>/target/bom.json` |

`<module>` là `libs/<lib>` hoặc `services/<service>`. Ngưỡng JaCoCo trong `pom.xml` gốc: **line coverage ≥ 80%**, **branch coverage ≥ 70%**, áp dụng cho từng module Maven sau các exclusion được cấu hình (`nitrogen-test-support` không đo, và cũng được loại khỏi coverage của Sonar vì đây là hạ tầng test). SonarQube có Quality Gate riêng, không đồng nghĩa với JaCoCo local.

Trên macOS, mở báo cáo bằng:

```bash
open services/delivery/target/site/jacoco/index.html
```

### SonarQube Cloud

CI đọc `SONAR_HOST_URL`, `SONAR_ORGANIZATION` từ GitHub Actions Variables và `SONAR_TOKEN` từ Actions Secrets. **Project key được cấu hình riêng theo service** bằng `SONAR_PROJECT_KEY_LEARNER`, `SONAR_PROJECT_KEY_AUTHORING`, `SONAR_PROJECT_KEY_DELIVERY`, `SONAR_PROJECT_KEY_NOTIFICATION`; job `sonar-libs` dùng `SONAR_PROJECT_KEY_LIBS`. Không mặc định sử dụng một project key chung từ root `pom.xml`.

Khi cần chạy thủ công, cung cấp `SONAR_TOKEN` qua môi trường an toàn, không ghi token trực tiếp vào command history hoặc file được commit:

```bash
./mvnw -B --no-transfer-progress verify sonar:sonar \
  -Dsonar.host.url=https://sonarcloud.io \
  -Dsonar.organization=nitrogen-nit
```

Chỉ chạy phân tích cho nhánh được gói dịch vụ hỗ trợ. Theo [tài liệu subscription của SonarQube Cloud](https://docs.sonarsource.com/sonarqube-cloud/administering-sonarcloud/managing-subscription/subscription-plans), Free plan hỗ trợ branch analysis cho nhánh chính và PR analysis khi đích là nhánh chính. Repository public không tự chứng minh organization đang dùng OSS plan.

Nếu gặp `Organization is not allowed to access data from non main branches`, báo cáo có thể đã upload thành công nhưng organization không được đọc kết quả của nhánh đó. Kiểm tra gói dịch vụ và nhánh chính trên Sonar; không xử lý bằng cách giả tên nhánh thành `main` hoặc coi bỏ chờ Quality Gate là đã đạt chất lượng.

Với flow `feature → dev → main`, **Backend CI** (`.github/workflows/ci.yml`) dùng job `changes` để xác định module ảnh hưởng; job `libs` và matrix `service` thực thi kiểm thử, format, phân tích tĩnh, `verify`/JaCoCo và đóng gói artifact theo phạm vi tương ứng. Job Sonar thực tế là **`sonar`** (matrix service) và **`sonar-libs`** (library); chỉ chạy có điều kiện với push `main`, PR vào `main` từ cùng repository và manual dispatch trên `main` sau khi các job tương ứng thành công. PR vào `dev` không kích hoạt Sonar trong cấu hình này. Đọc danh sách job thực tế và quy trình container tại [quy trình phát triển]({{ '/developer/development-process.html' | relative_url }}).

## Quy trình phát triển và release

Nhánh, commit, pull request, danh sách job CI, release `dev → main` và Definition of Done nằm ở [quy trình phát triển]({{ '/developer/development-process.html' | relative_url }}).
