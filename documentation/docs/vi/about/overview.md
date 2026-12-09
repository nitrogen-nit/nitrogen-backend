---
layout: default
permalink: /about/overview.html
title: "Tổng quan Nitrogen"
last_reviewed: 2026-12-09
lang: vi
ref: about/overview
---

# Tổng quan Nitrogen

Nitrogen là nền tảng học và luyện thi Hoá học THPT. Mã nguồn server hiện được chia thành các service learner, authoring, delivery và notification trong một Maven multi-module repository; Keycloak đã có trong kế hoạch nhưng chưa có trong repo.

## Phạm vi

learner quản lý tài khoản/hồ sơ, audit/security event, tiến độ học và flashcard. authoring chứa các module chương trình, dữ liệu hoá học, nội dung, ngân hàng câu hỏi và định nghĩa đề thi. delivery quản lý lượt luyện tập và dữ liệu chấm. notification gửi email theo event của service khác.

Các nhóm nghiệp vụ không đồng nghĩa mọi tính năng đã hoàn thành. Module identity trong learner có đăng ký/xác minh email nhưng chưa có nơi phát access token; authoring và các module progress/flashcard của learner mới có schema, chưa có code nghiệp vụ. Trạng thái cụ thể nằm ở [mục lục tài liệu]({{ '/' | relative_url }}) và [kiến trúc hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}).

## Đọc tài liệu theo vai trò

Developer bắt đầu từ [setup]({{ '/developer/setup.html' | relative_url }}), kiến trúc, bảo mật, quy ước và kiểm thử. Administrator đọc cấu hình/secrets, observability và xử lý sự cố. Hướng dẫn dành riêng cho học sinh/giáo viên sẽ được thêm khi có luồng sản phẩm tương ứng; không tạo trang trống chỉ để khớp cấu trúc Artemis.
