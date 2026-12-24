---
layout: default
permalink: /developer/glossary.html
title: "Thuật ngữ"
last_reviewed: 2026-12-21
lang: vi
ref: developer/glossary
---

# Thuật ngữ

Bảng thuật ngữ dùng chung cho mã nguồn, API và tài liệu Nitrogen. Tên enum, bảng và class được giữ nguyên để người đóng góp tìm kiếm trong repository.

## Kỳ thi và nội dung

| Thuật ngữ | Nghĩa |
|---|---|
| THPT | Kỳ thi tốt nghiệp trung học phổ thông. Đề Hoá từ năm 2025 có ba phần: trắc nghiệm nhiều lựa chọn, đúng/sai và trả lời ngắn. |
| HSA | Kỳ thi đánh giá năng lực của Đại học Quốc gia Hà Nội. |
| TSA | Kỳ thi đánh giá tư duy của Đại học Bách khoa Hà Nội. |
| Curriculum node | Một nút trong cây chương trình: lớp, chương, bài hoặc chủ đề. Là một giá trị của `OriginType` (`CURRICULUM_NODE`). |
| Exercise | Một câu hỏi. Nội dung, đáp án và lời giải nằm trong *exercise version* bất biến. |
| Exam variant | Một mã đề cụ thể đã khoá thứ tự câu và phương án. Là một giá trị của `OriginType` (`EXAM_VARIANT`). |
| Custom set | Bộ câu do người học hoặc giáo viên tự chọn (`CUSTOM_SET`). |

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
| Service | Ứng dụng Spring Boot triển khai độc lập dưới `services/`, sở hữu database riêng (`learner`, `authoring`, `delivery`, `notification`). |
| Module | Một gói nghiệp vụ trong service (`vn.nitrogen.<module>`), sở hữu một schema PostgreSQL. Ranh giới được Spring Modulith và ArchUnit kiểm tra. |
| Facade | Class trong package `api` của module, implement `ModuleApi`. Chỉ module khác trong cùng service được gọi. |
| Named interface | Package được module công bố cho module khác (`api`, `dto`, `events`), khai báo bằng `@NamedInterface`. |
| Module reference | Cột UUID trỏ sang dữ liệu của module hoặc service khác mà không có khoá ngoại; đánh dấu bằng `@ModuleReference`. |
| Shared library | Thư viện dưới `libs/`: `nitrogen-common`, `nitrogen-platform`, `nitrogen-account-replica`, `nitrogen-test-support`. Service chỉ phụ thuộc vào thư viện, không phụ thuộc vào nhau. |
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
