---
layout: default
permalink: /developer/guidelines/documentation.html
title: "Quy định viết tài liệu"
last_reviewed: 2026-12-21
lang: vi
ref: developer/guidelines/documentation
---

# Quy định viết tài liệu

Hướng dẫn biên soạn tài liệu dự án Nitrogen bằng Jekyll và Markdown, dành cho cộng tác viên và người bảo trì. Tài liệu hỗ trợ tiếng Việt và tiếng Anh, phân loại theo nhóm độc giả.

## Hai bản ngôn ngữ

Tài liệu có bản tiếng Việt và bản tiếng Anh với cùng cấu trúc:

| | Tiếng Việt | Tiếng Anh |
|---|---|---|
| Thư mục | `docs/vi/` (trang chủ: `documentation/index.md`) | `docs/en/` (trang chủ: `docs/en/index.md`) |
| URL | Gốc, ví dụ `/developer/setup.html` | Tiền tố `/en/`, ví dụ `/en/developer/setup.html` |
| Navigation | `_data/navigation.yml`, `sidebar_*.yml` | `_data/navigation_en.yml`, `sidebar_*_en.yml` |

Hai bản của một trang ghép với nhau bằng khoá `ref` giống nhau trong frontmatter. Layout dùng `ref` để hiện nút chuyển ngôn ngữ và thẻ `hreflang`.

- Mỗi trang phải có đủ hai bản. Script kiểm tra báo lỗi khi thiếu bản dịch, vì một trang chỉ có một ngôn ngữ sẽ làm nút chuyển ngôn ngữ biến mất và người đọc ngôn ngữ kia không biết trang tồn tại.
- Sửa nội dung ở một bản thì sửa bản kia trong cùng PR. Hai bản phải nói cùng một điều; câu chữ có thể khác để tự nhiên trong từng ngôn ngữ.
- Tên class, bảng, endpoint, lệnh, khoá cấu hình và giá trị enum giữ nguyên tiếng Anh ở cả hai bản.
- Một trang chỉ dùng một ngôn ngữ cho phần văn xuôi.

## Trang thuộc về đâu

| Thư mục (trong `docs/vi/` và `docs/en/`) | Người đọc | Nội dung |
|---|---|---|
| `about/` | Mọi người | Sản phẩm là gì, đang ở giai đoạn nào |
| `developer/` | Người viết code | Setup, quy trình, kiến trúc, service, quy ước, ADR, kiểm thử |
| `admin/` | Người vận hành | Cấu hình, secret, giám sát, xử lý sự cố |

Viết cho đúng người đọc của thư mục. Khi hai nhóm cùng cần biết về một tính năng, viết hai trang và liên kết với nhau, thay vì một trang lẫn nội dung của cả hai. Chỉ tạo thư mục cho học sinh hoặc giáo viên khi có hướng dẫn thật cho họ; không tạo trang rỗng để khớp cấu trúc của Artemis.

Trong `developer/`, mỗi loại nội dung có chỗ riêng:

| Loại | Nơi đặt | Ví dụ |
|---|---|---|
| Hướng dẫn làm một việc | Gốc `developer/` | Setup, quy trình phát triển |
| Giải thích cấu trúc | `architecture/` | Thiết kế hệ thống, messaging |
| Tham chiếu một service hoặc module | `services/` | identity (learner), practice (delivery) |
| Quy tắc phải tuân theo | `guidelines/` | Coding conventions, review checklist |
| Quyết định và lý do | `decisions/` | ADR |

Không đưa ghi chú nội bộ, kế hoạch sprint, danh sách công việc hoặc lịch sử chỉnh sửa ngắn hạn vào tài liệu công khai. Thảo luận và theo dõi công việc trong GitHub Issues/PR; thông tin có giá trị lâu dài được biên soạn thành hướng dẫn, đặc tả hoặc ADR.

## Frontmatter và tiêu đề

Mọi trang có `layout: default`, `title`, `permalink`, `lang` (`vi` hoặc `en`) và `ref`. `ref` là đường dẫn của bản tiếng Việt bỏ dấu `/` đầu và đuôi `.html`, ví dụ `developer/setup`; trang chủ dùng `home`.

Layout Jekyll sử dụng H1 do tác giả viết; bắt đầu mỗi trang bằng đúng một H1 tương ứng `title` trong front matter.

`last_reviewed` chỉ được cập nhật sau khi xác minh tài liệu với source code, contracts, cấu hình và quy trình vận hành tương ứng. Sửa chính tả không phải là review kỹ thuật.

Trang chỉ xuất hiện trên website khi có trong sidebar của ngôn ngữ đó. Thêm vào sidebar của cả hai ngôn ngữ và liên kết từ các trang liên quan trong cùng thay đổi.

## Heading và anchor

Anchor của heading sinh ra từ nội dung heading, và mục lục bên phải dựng từ các H2 và H3.

- **Không đánh số heading.** `### 2A. Chạy bằng Docker` tạo anchor chứa số. Khi chèn một mục mới, các liên kết cũ vẫn hợp lệ về cú pháp nhưng trỏ nhầm chỗ, và không công cụ nào phát hiện được. Để heading nói nội dung, để thứ tự cho trang tự thể hiện. Các bước tuần tự viết bằng danh sách có số.
- **Không nhảy cấp.** Sau H1 là H2; H4 nằm ngay dưới H2 làm hỏng mục lục.
- **Không trùng heading trong một trang**, vì hai anchor trùng sẽ thành `#ten` và `#ten-1` mà người đọc không phân biệt được.

## Nội dung bền vững, hướng đến người đọc

- Trang `developer/` cung cấp hướng dẫn thực hiện, API/contracts, nguyên tắc kiến trúc và quy ước phát triển. **Không đính kèm mã công việc, tiến độ sprint, trạng thái triển khai hoặc nhật ký phát triển.**
- Viết các quy định như hành vi và ràng buộc rõ ràng, có thể kiểm chứng. Không trình bày thiết kế chưa có giao diện hoặc contract như khả năng có thể sử dụng ngay.
- Quyết định thiết kế và lý do nằm trong ADR; các vấn đề đang thảo luận hoặc chưa chốt nằm trong GitHub Issues/PR.
- Bảng thuật ngữ chỉ định nghĩa các khái niệm cần thiết để đọc tài liệu; không dùng nhãn tiến độ như “planned” hoặc “TODO”.
- Giới hạn bảo mật đặt trong khối `> **Giới hạn bảo mật:** ...` ngay cạnh API liên quan, không dồn xuống cuối trang.
- Khi trích số liệu (cổng, tên database, số bảng), lấy từ code và nói nguồn, ví dụ "theo `application.yml` của từng service".

## Gọi tên

- Dùng backtick cho thứ là code: đường dẫn, tên class, method, bảng, cột, khoá cấu hình, lệnh, giá trị enum.
- Dùng chữ đậm cho nhãn trên giao diện, viết đúng như sản phẩm hiển thị, ví dụ **Sign in** hoặc **Submit**.
- Dùng thuật ngữ trong [thuật ngữ]({{ '/developer/glossary.html' | relative_url }}). Thêm từ mới vào cả hai bản trước khi dùng ở nhiều trang.

## Sơ đồ và hình ảnh

Viết sơ đồ bằng Mermaid trong khối ```mermaid. Dùng `flowchart` cho cấu trúc và `sequenceDiagram` cho luồng tương tác. Dịch nhãn theo ngôn ngữ của trang.

Giữ nhãn ngắn, dùng màu trung tính và đoạn nối thẳng hoặc gấp khúc. Thêm chú thích dưới sơ đồ khi cần.

Ảnh phục vụ một trang đặt trong thư mục `assets/` gần trang đó; tài nguyên giao diện website ở `documentation/assets/`. Ảnh chụp màn hình phải lấy từ ứng dụng thật với dữ liệu hợp lý, không dùng ảnh dựng lại hay ảnh do AI tạo. Chỉ thêm ảnh khi nó giúp người đọc làm được việc.

## Liên kết

Liên kết nội bộ dùng permalink qua Liquid để giữ `baseurl` của GitHub Pages, và chỉ trỏ tới trang cùng ngôn ngữ (bản tiếng Anh dùng tiền tố `/en/`):

{% raw %}
```markdown
[Setup local]({{ '/developer/setup.html' | relative_url }})
[Local setup]({{ '/en/developer/setup.html' | relative_url }})
```
{% endraw %}

Tham chiếu tới code ghi đường dẫn trong backtick, ví dụ `services/delivery/src/main/resources/db/migration/`, thay vì link GitHub theo branch: link theo branch hỏng khi file di chuyển, còn đường dẫn trong repository thì tìm được bằng IDE.

## Di chuyển và đổi tên trang

Khi đổi permalink:

1. Tạo file trong `documentation/redirects/` với `permalink` cũ và `redirect_target` mới, theo mẫu các file đã có, cho cả hai ngôn ngữ.
2. Cập nhật sidebar, các liên kết tới trang và README gốc nếu có trỏ tới.
3. Giữ `ref` không đổi nếu vẫn là cùng một trang.
4. Chạy kiểm tra bên dưới.

## Bảo trì và kiểm tra

Tài liệu đổi cùng PR với code khi thay đổi endpoint, event, cấu hình, lệnh hoặc quy trình vận hành. Reviewer từ chối PR đổi hành vi mà không sửa tài liệu liên quan ở cả hai ngôn ngữ.

Trước khi merge, chạy từ gốc repository:

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Script kiểm tra frontmatter, permalink trùng, `lang`/`ref`, bản dịch còn thiếu, trang thiếu trong sidebar, sidebar hoặc liên kết trỏ sang ngôn ngữ khác, liên kết nội bộ và redirect. Build Jekyll xem trong `documentation/README.md`; workflow **Documentation** chạy cả hai trên PR.
