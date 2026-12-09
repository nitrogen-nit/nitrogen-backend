---
layout: default
permalink: /developer/glossary.html
title: "Thuật ngữ"
last_reviewed: 2026-12-09
lang: vi
ref: developer/glossary
---

# Thuật ngữ

Bảng thuật ngữ dùng chung cho code, tài liệu, task Jira và review. Khi một từ có tên trong code, dùng đúng tên đó (enum, bảng, class) để người đọc tìm được trong repository. Thuật ngữ đánh dấu *(dự kiến)* chưa có code.

## Kỳ thi và nội dung

| Thuật ngữ | Nghĩa |
|---|---|
| THPT | Kỳ thi tốt nghiệp trung học phổ thông. Đề Hoá từ năm 2025 có ba phần: trắc nghiệm nhiều lựa chọn, đúng/sai và trả lời ngắn. |
| HSA | Kỳ thi đánh giá năng lực của Đại học Quốc gia Hà Nội. |
| TSA | Kỳ thi đánh giá tư duy của Đại học Bách khoa Hà Nội. |
| Curriculum node | Một nút trong cây chương trình: lớp, chương, bài hoặc chủ đề. Là một giá trị của `OriginType` (`CURRICULUM_NODE`). |
| Exercise | Một câu hỏi. Nội dung, đáp án và lời giải nằm trong *exercise version* bất biến. |
| Stimulus | Ngữ liệu dùng chung cho một nhóm câu hỏi (câu chùm), dùng nhiều trong HSA/TSA. *(dự kiến)* |
| Exam variant | Một mã đề cụ thể đã khoá thứ tự câu và phương án. Là một giá trị của `OriginType` (`EXAM_VARIANT`). |
| Custom set | Bộ câu do người học hoặc giáo viên tự chọn (`CUSTOM_SET`). |
| Scoring policy | Quy tắc đổi kết quả chấm thành điểm, có version. *(dự kiến)* |

## Luyện tập và chấm điểm

| Thuật ngữ | Nghĩa |
|---|---|
| Attempt | Một lượt làm bài của một người dùng trên một origin (`practice_attempts`). |
| Attempt kind | Loại lượt làm: `TOPIC_PRACTICE`, `EXAM_PRACTICE`, `REVIEW`. |
| Origin | Đối tượng mà attempt bắt nguồn: `originType` + `originId`. |
| Attempt item | Snapshot một câu hỏi trong attempt, chụp tại lúc bắt đầu để điểm không đổi khi nội dung có version mới (`attempt_items`). |
| Response | Câu trả lời hiện tại của một attempt item (`exercise_responses`). |
| Grading run | Một lần chấm của attempt: chấm tự động, chấm lại hoặc sửa điểm thủ công (`grading_runs`). Lần chấm mới thay thế lần cũ qua `supersedes_run_id`. |
| Topic result | Điểm theo chủ đề do một grading run tạo ra; nguồn dữ liệu cho Progress (`attempt_topic_results`). |
| Score final | Điểm đã chốt, không còn grading run nào đang chạy (`score_final`). |

## Kiến trúc

| Thuật ngữ | Nghĩa |
|---|---|
| Service | Một ứng dụng Spring Boot triển khai độc lập dưới `services/`, có database riêng. Hiện có core, content và learning-runtime (tên theo kế hoạch v3; notification sẽ thêm sau). |
| Module | Một gói nghiệp vụ trong service (`vn.nitrogen.<module>`), sở hữu một schema PostgreSQL. Ranh giới được Spring Modulith và ArchUnit kiểm tra. |
| Facade | Class trong package `api` của module, implement `ModuleApi`. Chỉ module khác trong cùng service được gọi. |
| Named interface | Package được module công bố cho module khác (`api`, `dto`, `events`), khai báo bằng `@NamedInterface`. |
| Module reference | Cột UUID trỏ sang dữ liệu của module hoặc service khác mà không có khoá ngoại; đánh dấu bằng `@ModuleReference`. |
| Shared library | Thư viện dưới `libs/`: `nitrogen-common`, `nitrogen-platform`, `nitrogen-test-support`. Service chỉ phụ thuộc vào thư viện, không phụ thuộc vào nhau. |
| Outbox | Bảng `integration.outbox_events`: event được ghi cùng transaction với dữ liệu nghiệp vụ, rồi publisher đẩy lên RabbitMQ. |
| Lease | Khoảng thời gian một publisher giữ quyền gửi một bản ghi outbox, để hai publisher không gửi cùng một event. |
| Processed message | Bản ghi trong `integration.processed_messages` để consumer bỏ qua message đã xử lý (consumer idempotent). |
| Message contract | JSON Schema của một event, đặt tên `<service>.<event>.v<version>`, ví dụ `identity.user-registered.v1`. |
| Idempotency key | Khoá do client gửi để request lặp lại không tạo bản ghi mới. |
| Correlation ID | Mã gắn vào mọi log của một request, để lần theo request qua nhiều service. |

## Vận hành

| Thuật ngữ | Nghĩa |
|---|---|
| Profile `web` | Vai trò phục vụ HTTP API. |
| Profile `worker` | Vai trò chạy job nền; chạy tách khỏi `web`. |
| Profile `core` | Tự bật cùng `web` và `worker` (profile group); chứa service và facade nghiệp vụ dùng ở cả hai vai trò. |
| Profile `local`, `dev`, `prod` | Môi trường chạy; xem [environment và secrets]({{ '/admin/environment-and-secrets.html' | relative_url }}). |
| `nitrogen-defaults.yml` | Cấu hình chung trong `nitrogen-platform`, được mọi service import. |
