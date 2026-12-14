---
layout: default
permalink: /developer/guidelines/documentation.html
title: "Quy định viết tài liệu"
last_reviewed: 2026-12-09
lang: vi
ref: developer/guidelines/documentation
---

# Quy định viết tài liệu

Trang này áp dụng cho mọi trang dưới `documentation/`. Cách tổ chức tham khảo tài liệu của Artemis (chia theo người đọc, mỗi nhóm một sidebar), nhưng Nitrogen giữ Jekyll và Markdown thay vì Docusaurus và MDX, và có hai bản ngôn ngữ. Mỗi quy tắc đều kèm lý do, để khi cần thay đổi thì biết mình đang đánh đổi điều gì.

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

Không commit tài liệu thiết kế nháp, kế hoạch hay ghi chú làm việc. Những thứ đó thuộc về task Jira hoặc mô tả PR; phần nào còn giá trị lâu dài thì viết thành trang cho một người đọc cụ thể.

## Frontmatter và tiêu đề

Mọi trang có `layout: default`, `title`, `permalink`, `lang` (`vi` hoặc `en`) và `ref`. `ref` là đường dẫn của bản tiếng Việt bỏ dấu `/` đầu và đuôi `.html`, ví dụ `developer/setup`; trang chủ dùng `home`.

Layout Jekyll hiện tại không tự sinh tiêu đề, nên nội dung bắt đầu bằng đúng một H1 trùng với `title`. Đây là điểm khác Artemis: Docusaurus sinh H1 từ `title`, còn ở đây phải viết tay.

`last_reviewed` chỉ cập nhật khi đã đối chiếu nội dung với code của nhánh hiện tại. Sửa chính tả không phải là review.

Trang chỉ xuất hiện trên website khi có trong sidebar của ngôn ngữ đó. Thêm vào sidebar của cả hai ngôn ngữ và liên kết từ các trang liên quan trong cùng thay đổi.

## Heading và anchor

Anchor của heading sinh ra từ nội dung heading, và mục lục bên phải dựng từ các H2 và H3.

- **Không đánh số heading.** `### 2A. Chạy bằng Docker` tạo anchor chứa số. Khi chèn một mục mới, các liên kết cũ vẫn hợp lệ về cú pháp nhưng trỏ nhầm chỗ, và không công cụ nào phát hiện được. Để heading nói nội dung, để thứ tự cho trang tự thể hiện. Các bước tuần tự viết bằng danh sách có số.
- **Không nhảy cấp.** Sau H1 là H2; H4 nằm ngay dưới H2 làm hỏng mục lục.
- **Không trùng heading trong một trang**, vì hai anchor trùng sẽ thành `#ten` và `#ten-1` mà người đọc không phân biệt được.

## Hiện trạng và thiết kế

Người đọc phải phân biệt được cái đã chạy và cái mới là thiết kế. Đây là lỗi tài liệu tốn kém nhất: một luồng chưa có endpoint được mô tả như đã xong sẽ khiến người tích hợp mất công tìm.

- Trang trong `developer/` mô tả hành vi của code trên nhánh chính, viết như sự thật: không ghi mã task Jira, không kể tiến độ ("chưa làm", "sẽ thêm ở NIT-xxx"). Tiến độ thuộc về Jira; kế hoạch và thiết kế chưa có code thuộc về task hoặc ADR.
- Tính năng chưa có code thì không mô tả như đã có; nếu cần nhắc tới, nói rõ hành vi hiện tại của code (ví dụ "không API nào chuyển attempt sang trạng thái khác").
- Thuật ngữ miền chưa có code trong bảng thuật ngữ đánh dấu *(dự kiến)* (bản tiếng Anh: *(planned)*).
- Giới hạn bảo mật đặt trong khối `> **Giới hạn bảo mật:** ...` ngay cạnh API liên quan, không dồn xuống cuối trang.
- Khi trích số liệu (cổng, tên database, số bảng), lấy từ code và nói nguồn, ví dụ "theo `application.yml` của từng service".

## Gọi tên

- Dùng backtick cho thứ là code: đường dẫn, tên class, method, bảng, cột, khoá cấu hình, lệnh, giá trị enum.
- Dùng chữ đậm cho nhãn trên giao diện, viết đúng như giao diện hiển thị, ví dụ **Start sprint** trên Jira.
- Dùng thuật ngữ trong [thuật ngữ]({{ '/developer/glossary.html' | relative_url }}). Thêm từ mới vào cả hai bản trước khi dùng ở nhiều trang.

## Sơ đồ và hình ảnh

Sơ đồ tuần tự viết bằng Mermaid trong khối ` ```mermaid `; `assets/site.js` render theo theme. Sơ đồ kiến trúc (thành phần, triển khai, dữ liệu) là file SVG sinh bằng `documentation/scripts/architecture-diagrams.py`: sửa script rồi chạy lại, không sửa tay file SVG. Cả hai dạng đều là văn bản, review được trong diff. Nhãn trong sơ đồ dịch theo ngôn ngữ của trang.

Quy ước vẽ sơ đồ kiến trúc: khung chữ nhật góc vuông; đường nối chỉ gồm đoạn ngang và dọc, không cong, không đi vòng qua hộp khác, không tạo vòng lặp; nét đứt cho phụ thuộc lỏng (JWKS, tham chiếu UUID); stereotype UML trong `«»`; mỗi hình có chú thích in nghiêng ngay bên dưới.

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
