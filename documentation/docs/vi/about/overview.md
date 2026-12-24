---
layout: default
permalink: /about/overview.html
title: "Tổng quan Nitrogen"
last_reviewed: 2026-12-25
lang: vi
ref: about/overview
---

# Tổng quan Nitrogen

Nitrogen là nền tảng học và luyện thi Hoá học THPT. Mã nguồn server hiện được chia thành các service learner, authoring, delivery và notification trong một Maven multi-module repository; Keycloak đảm nhận đăng nhập và phát access token.

## Phạm vi

- Learner tạo hồ sơ từ tài khoản Keycloak và lưu nhật ký kiểm toán, sự kiện bảo mật.
- Authoring lưu chương trình học và kiểm tra cấu trúc phân cấp khối lớp, chương, bài học và chủ đề.
- Delivery cho phép người học tạo và đọc lượt luyện tập của mình.
- Notification đọc event tài khoản để duy trì bản sao local. Chức năng gửi email theo event của backend chưa được triển khai.

[Tài liệu quyền sở hữu module]({{ '/developer/architecture/module-ownership.html' | relative_url }}) liệt kê schema và bảng của từng service.

## Đọc tài liệu theo vai trò

Developer bắt đầu từ [setup]({{ '/developer/setup.html' | relative_url }}), kiến trúc, bảo mật, quy ước và kiểm thử. Administrator đọc cấu hình/secrets, observability và xử lý sự cố. Hướng dẫn dành riêng cho học sinh/giáo viên sẽ được thêm khi có luồng sản phẩm tương ứng; không tạo trang trống chỉ để khớp cấu trúc Artemis.
