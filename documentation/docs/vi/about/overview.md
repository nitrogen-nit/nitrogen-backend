---
layout: default
permalink: /about/overview.html
title: "Tổng quan Nitrogen"
last_reviewed: 2026-12-09
lang: vi
ref: about/overview
---

# Tổng quan Nitrogen

Nitrogen là nền tảng học và luyện thi Hoá học THPT. Mã nguồn server hiện được chia thành identity-service, authoring-service, practice-service và learning-service trong một Maven multi-module repository.

## Phạm vi

Identity quản lý tài khoản và audit/security event. Authoring chứa các module nội dung, ngân hàng câu hỏi và định nghĩa đề thi. Practice quản lý lượt luyện tập và dữ liệu chấm. Learning chứa progress và flashcard.

Các nhóm nghiệp vụ không đồng nghĩa mọi tính năng đã hoàn thành. Identity có đăng ký/xác minh email nhưng chưa phát access token; Authoring và Learning mới có schema, chưa có code nghiệp vụ. Trạng thái cụ thể nằm ở [mục lục tài liệu]({{ '/' | relative_url }}) và [kiến trúc hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}).

## Đọc tài liệu theo vai trò

Developer bắt đầu từ [setup]({{ '/developer/setup.html' | relative_url }}), kiến trúc, bảo mật, quy ước và kiểm thử. Administrator đọc cấu hình/secrets, observability và xử lý sự cố. Hướng dẫn dành riêng cho học sinh/giáo viên sẽ được thêm khi có luồng sản phẩm tương ứng; không tạo trang trống chỉ để khớp cấu trúc Artemis.
