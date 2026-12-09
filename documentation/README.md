# Nitrogen Documentation

Tổ chức nội dung theo người đọc, tham khảo Artemis, giữ website Jekyll hiện có, và có hai bản tiếng Việt và tiếng Anh.

## Cấu trúc

- docs/vi/ và docs/en/: hai bản ngôn ngữ cùng cấu trúc
  - about/: sản phẩm và hiện trạng;
  - developer/: setup, quy trình phát triển, thuật ngữ, architecture, security, services, guidelines, decisions (ADR), testing/release;
  - admin/: environment/secrets, observability, troubleshooting.
- index.md: trang chủ tiếng Việt (URL /); docs/en/index.md: trang chủ tiếng Anh (URL /en/).
- _data/navigation.yml + sidebar_about.yml, sidebar_developer.yml, sidebar_admin.yml: điều hướng tiếng Việt.
- _data/navigation_en.yml + sidebar_*_en.yml: điều hướng tiếng Anh.
- _layouts/ và assets/: giao diện website, gồm nút chuyển ngôn ngữ dựa trên khoá ref trong frontmatter.
- redirects/: chuyển các URL cũ tới trang hiện hành.

Mỗi trang có frontmatter lang (vi hoặc en) và ref; hai bản của cùng một trang dùng chung ref. Bản tiếng Việt dùng URL gốc để giữ nguyên các liên kết đã có, bản tiếng Anh dùng tiền tố /en/.

Chỉ thêm student/instructor khi có tài liệu phục vụ các đối tượng này. Không tạo thư mục hoặc trang rỗng để sao chép toàn bộ Artemis.

## Kiểm tra cấu trúc và liên kết

Chạy từ gốc repository, cần Node.js 22 trở lên:

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Kiểm tra này xác minh sidebar, permalink, lang/ref, bản dịch còn thiếu, liên kết nhầm ngôn ngữ, redirect và liên kết nội bộ; không thay thế build Jekyll.

## Chạy và build website

Cần Ruby tương thích với Jekyll 3.10 và Bundler. Chạy từ gốc repository:

```bash
cd documentation
bundle install
bundle exec jekyll serve --host 127.0.0.1
# Build production tĩnh:
JEKYLL_ENV=production bundle exec jekyll build
```

Website local mặc định tại http://127.0.0.1:4000/nitrogen-backend/. Cấu hình baseurl nằm trong _config.yml. Không commit _site, .jekyll-cache, vendor hoặc .bundle.

## GitHub Pages

Workflow .github/workflows/documentation.yml build từ documentation/ và kiểm cấu trúc trên PR. Deploy chỉ thực hiện sau push main hoặc chạy thủ công trên main, dùng environment github-pages. Trên GitHub, đặt Settings → Pages → Build and deployment → Source thành GitHub Actions; cấu hình này không được thay đổi bởi việc sửa file local. Nguồn branch /docs cũ không dùng được sau khi di chuyển thư mục.

GitHub Pages action dùng môi trường build của action; Gemfile ở đây phục vụ chạy local. Chưa có kết quả CI chỉ từ việc thêm workflow. Xem [tài liệu GitHub Pages](https://docs.github.com/en/pages/getting-started-with-github-pages/using-custom-workflows-with-github-pages).

## Viết nội dung

Đọc docs/vi/developer/guidelines/documentation.md (bản tiếng Anh: docs/en/developer/guidelines/documentation.md). Thay đổi tài liệu cùng PR với code, đăng ký trang vào sidebar phù hợp và giữ liên kết tới code/contract hiện hành.
