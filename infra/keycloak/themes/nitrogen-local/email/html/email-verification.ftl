<!doctype html>
<html lang="vi">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
</head>
<body style="margin:0;padding:0;background:#f5faf7;font-family:Arial,sans-serif;color:#16261f">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#f5faf7">
    <tr>
      <td align="center" style="padding:32px 16px">
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:480px;background:#ffffff;border:1px solid #d9e5de">
          <tr>
            <td style="padding:20px 32px;background:#103828;color:#ffffff;font-size:20px;font-weight:bold">Nitrogen</td>
          </tr>
          <tr>
            <td style="padding:32px;font-size:16px;line-height:1.6">
              <h1 style="margin:0 0 16px;font-size:22px;line-height:1.3;color:#103828">Chào ${(user.firstName)!"bạn"},</h1>
              <p style="margin:0 0 24px">Bấm nút bên dưới để xác minh email và bắt đầu học trên Nitrogen.</p>
              <table role="presentation" cellpadding="0" cellspacing="0">
                <tr>
                  <td style="background:#1a7a4c">
                    <a href="${link}" style="display:inline-block;padding:12px 24px;color:#ffffff;font-weight:bold;text-decoration:none">Xác minh email</a>
                  </td>
                </tr>
              </table>
              <p style="margin:24px 0 0;font-size:13px;color:#4f655a">Liên kết hết hạn sau ${linkExpiration} phút. Nếu bạn không đăng ký, hãy bỏ qua thư này.</p>
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>
