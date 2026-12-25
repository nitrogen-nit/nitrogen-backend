# Danh sách mật khẩu bị cấm

`common-passwords.txt` được realm `nitrogen` dùng qua luật `passwordBlacklist(common-passwords.txt)`. Mọi môi trường chạy realm này phải mount thư mục vào `/opt/keycloak/data/password-blacklists`.

## Nguồn

- 7 dòng đầu do dự án tự thêm (mẫu tiếng Việt, tên sản phẩm, chuỗi dễ đoán).
- Phần còn lại lấy từ [SecLists](https://github.com/danielmiessler/SecLists), file `Passwords/Common-Credentials/xato-net-10-million-passwords-1000000.txt`, commit `66bc23da38eb2bac96c8e0d8b4c661069cfc2355`. Giấy phép MIT, xem `LICENSE-SecLists`.
- SHA-256 file gốc: `424a3e03a17df0a2bc2b3ca749d81b04e79d59cb7aeec8876a5a3f308d0caf51`.

Danh sách chỉ giữ mật khẩu ASCII dài 12–128 ký tự, đổi sang chữ thường, bỏ dòng trùng và dòng có dạng email. Mật khẩu ngắn hơn đã bị luật `length(12)` chặn; nếu giảm độ dài tối thiểu thì phải lọc lại từ file gốc.

## Thêm mật khẩu

Thêm mỗi mật khẩu một dòng, **viết thường**: Keycloak đổi mật khẩu người dùng sang chữ thường trước khi so. Khởi động lại Keycloak để nạp lại file, rồi chạy `./scripts/verify-keycloak-login-policy.sh`.

Đây là danh sách tĩnh, không thay cho việc tra cứu dịch vụ mật khẩu lộ được cập nhật liên tục.
