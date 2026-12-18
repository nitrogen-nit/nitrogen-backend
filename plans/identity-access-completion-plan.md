# Kế hoạch hoàn thiện đăng nhập, đăng xuất, phân quyền và log — bản cập nhật

Ngày cập nhật: 14/12/2026 · Dự án Nitrogen · Trạng thái: phương án T01 đã chốt, chờ triển khai và nghiệm thu.

## 1. Mục tiêu và phạm vi

Triển khai Keycloak cho xác thực, mỗi service xác minh JWT cục bộ, learner quản lý tài khoản nghiệp vụ và đồng bộ trạng thái qua transactional outbox/event. Ưu tiên tính nhất quán dữ liệu, khả năng phục hồi và kiểm chứng quyền trong điều kiện lỗi.

Phạm vi chính là backend, gateway, cấu hình Keycloak, migration identity, log/audit và vận hành. Frontend Vue tích hợp sau; đội frontend cung cấp theme React + Keycloakify dưới dạng JAR có phiên bản. Nghiệm thu browser/PKCE vẫn phải thực hiện trước khi frontend hoàn tất.

Kết quả cần đạt:

- Đăng ký, xác minh email, đăng nhập mật khẩu/Google, refresh, logout và khôi phục mật khẩu qua Keycloak.
- MFA bắt buộc cho TEACHER/ADMIN, kể cả Google và phiên SSO đang tồn tại; STUDENT có thể tự bật.
- User principal và service principal tách biệt; kiểm quyền chức năng và quyền trên tài nguyên ở cả bốn service.
- Giữ UUID người dùng và các liên kết nghiệp vụ hiện có khi chuyển đổi.
- Khóa tài khoản có hành vi đo được; không tuyên bố khóa tức thì trên toàn hệ thống.
- Có log bảo mật, audit quản trị, cảnh báo, retry, backfill và runbook phục hồi.

Không cố định ngày hoàn tất theo Sprint 2–7. Chỉ gán Sprint sau khi tách task, ước lượng năng lực và đối soát backlog đang có. Phần auth của ticket vận hành/UAT không đại diện cho toàn bộ ticket đó.

## 2. Baseline và nguyên tắc chuyển đổi

Baseline rà soát: commit `5f7618d` và các thay đổi chưa commit tại thời điểm đánh giá. Cần ghi lại SHA thực tế trước mỗi đợt nghiệm thu.

| Hạng mục | Hiện trạng cần đối soát |
| --- | --- |
| NIT-152/NIT-154 | Jira In Progress; đã có code shared security, còn thay đổi local. Chỉ đóng khi có kết quả CI và nghiệm thu. |
| NIT-156 | Có thay đổi database/role trong lịch sử code; Jira còn To Do. Cần xác minh môi trường chạy thật. |
| Identity | Có `identity.users`, `identity.oauth_accounts`; trạng thái hiện có gồm ACTIVE/DISABLED/PENDING. |
| NIT-174 | Done; truy cập attempt không thuộc chủ sở hữu trả 404. Giữ hành vi này. |
| Logging | Có nền JSON/correlation/metrics; cần hoàn thiện security event và pipeline thu thập. |
| Auth cũ | Còn code và dữ liệu; chuyển đổi theo expand–migrate–contract qua nhiều release. |

Không xóa stash, nhánh hoặc thay đổi local như một bước mặc định của kế hoạch. Kiểm kê và bảo toàn công việc trước khi merge/chuyển nhánh.

## 3. Quyết định kiến trúc

| Mã | Quyết định |
| --- | --- |
| D1 | Keycloak quản lý credential, MFA, session và phát token. Backend không nhận mật khẩu sau cutover. |
| D2 | Production/staging dùng Authorization Code + PKCE S256. Direct grant chỉ ở cấu hình dev riêng; không dùng để nghiệm thu MFA. |
| D3 | Giữ `users.id` làm UUID nghiệp vụ; mở rộng liên kết identity hiện có để lưu `(issuer, subject)` duy nhất. Không tạo bảng `accounts` trùng trách nhiệm với `users`. |
| D4 | Learner là nguồn chuẩn cho trạng thái tài khoản. Ba service khác giữ projection và nhận event có version. |
| D5 | JWT được kiểm cục bộ: chữ ký, thuật toán cho phép, issuer, audience, thời hạn, subject và hợp đồng loại token. Không gọi Keycloak ở mọi request. |
| D6 | Mỗi service có confidential client riêng; nhận diện service principal bằng claim phân loại do realm quản lý kết hợp allowlist client, audience và scope. API nội bộ yêu cầu audience của API đích và scope theo nghiệp vụ, ví dụ `accounts:read`. Sự có mặt của `client_id` không xác định loại principal. |
| D7 | Access token khởi điểm 5 phút; quyền trong token có thể cũ đến khi token hết hạn. Thao tác quản trị nhạy cảm kiểm quyền hiện tại tại learner và mức MFA của phiên. Tính clock skew vào thời gian chấp nhận JWT thực tế. |
| D8 | Khóa được ghi trước tại learner; đồng bộ Keycloak bằng công việc lưu bền vững. Mở khóa/cấp thêm quyền chỉ báo hoàn tất khi các bước bắt buộc thành công. |
| D9 | Frontend/API cùng origin qua gateway; Keycloak có hostname riêng. Internal API, database, broker và management endpoint nằm trong mạng riêng. |
| D10 | Log đăng nhập Keycloak vào Loki; audit nghiệp vụ/quản trị lưu bền vững trong database. Không viết custom Keycloak SPI chỉ để sao chép log. |
| D11 | Không log token/password/OTP/Authorization; không ghi email trong service log. UUID, IP và correlation là metadata, không là Loki index label hoặc metric label. |
| D12 | Gỡ code auth cũ sau nghiệm thu cutover; drop schema ở release tiếp theo sau thời gian quan sát và kiểm tra phục hồi. |

## 4. Thiết kế dữ liệu và xử lý request

### 4.1 Identity và migration

- Giữ `identity.users` và UUID hiện có. Mở rộng `identity.oauth_accounts` hoặc migration đổi tên tương thích để thêm issuer; không thay đổi ý nghĩa của `provider_subject` cũ mà không phân loại dữ liệu.
- Liên kết Keycloak theo cặp issuer/subject chính xác; không suy ra issuer từ provider cũ một cách tùy tiện và không tự động ghép tài khoản chỉ dựa vào email.
- Giữ ACTIVE/DISABLED/PENDING khi chưa có lý do nghiệp vụ để đổi enum. DISABLED là trạng thái khóa nghiệp vụ; khóa tạm do brute-force thuộc Keycloak và được phân biệt trong log/UI.
- Kiểm kê tài khoản cũ, foreign key, bảng role, credential và dữ liệu OAuth trước migration. Với tài khoản cũ chưa liên kết, dùng quy trình xác minh/liên kết hoặc tái kích hoạt được duyệt; không tự tạo user mới khi có nguy cơ mất liên kết dữ liệu.
- Flyway theo hướng thêm schema trước, backfill theo batch có checkpoint, kiểm tra trùng/mồ côi/số lượng và bảo toàn UUID. Bản ghi legacy chưa xác định được issuer không bị gán giả để vượt constraint.
- Unique constraint cho liên kết OIDC sau khi dữ liệu đã được làm sạch. Ghi rõ việc quản lý NULL/legacy rows và trình tự siết constraint.
- Có dry-run trên bản sao dữ liệu đại diện, backup, kiểm thử restore và kế hoạch phục hồi tương thích với dữ liệu mới phát sinh.

### 4.2 Luồng API

1. Gateway kiểm routing/rate limit, thay thế forwarded header từ nguồn không tin cậy và gán request ID.
2. Backend kiểm JWT trước khi tin cậy bất kỳ claim nào.
3. Phân loại user/service principal theo hợp đồng token; trường hợp không hợp lệ bị từ chối.
4. User principal được resolve `(iss, sub)` sang UUID và trạng thái. Service principal không đi qua JIT người dùng.
5. Kiểm annotation quyền rồi kiểm quyền trên từng tài nguyên bằng AccessPolicy.
6. Ghi log/audit và metric đúng tầng; MDC phải được dọn sau request.

Learner tra trạng thái tại DB cho mỗi request cần user principal; giai đoạn đầu không cache ACTIVE tại learner để giữ cam kết khóa sau commit. Chỉ tối ưu cache sau khi đo và chứng minh cơ chế invalidation trên mọi instance.

`AccountResolver` cần kết quả có kiểu: active, inactive, unknown và unavailable; không dùng một `Optional.empty()` chung cho mọi lỗi. JWT lỗi/không đủ điều kiện xác thực trả 401; thiếu quyền chức năng trả 403; tài nguyên không thuộc người dùng trả 404 theo NIT-174. Lỗi dependency cần thiết trả 503, không cho phép truy cập và không giả thành token sai.

Public endpoint không yêu cầu token. Nếu client gửi bearer token sai, filter có thể trả 401 trước bước permitAll; phải ghi rõ và kiểm thử. Endpoint bootstrap `/me` có chính sách riêng để JIT, không bị từ chối chỉ vì hồ sơ chưa tồn tại.

### 4.3 JIT và projection

- `/api/v1/me` là điểm bootstrap hồ sơ sau đăng nhập; chỉ tạo hồ sơ khi token và điều kiện email đã hợp lệ. Client gọi `/me` trước API nghiệp vụ của service khác.
- JIT ghi user/link/outbox/audit trong transaction; concurrent request không tạo trùng, xử lý unique-conflict bằng đọc lại an toàn sau rollback transaction lỗi.
- Ba service có projection gồm user_id, issuer, subject, status, source_version và thời điểm đồng bộ. Projection không giữ password/token hoặc email nếu không cần nghiệp vụ.
- Producer phát account provision/status event bằng outbox, version tăng đơn điệu theo user. Consumer idempotent và chỉ nhận version mới hơn, cập nhật projection rồi vô hiệu cache sau commit.
- Tránh race khiến cache ACTIVE bị ghi lại sau event khóa; có test concurrent read/update và cache invalidation trên nhiều instance. TTL chỉ là lớp dự phòng.
- Projection miss gọi internal lookup có timeout bằng service credential; lưu bằng quy tắc version như consumer. Không dùng fallback để tự tạo user hoặc ghi đè trạng thái mới bằng snapshot cũ.
- Đo độ mới theo mốc tiến độ từ learner đi qua cùng luồng dữ liệu, theo từng luồng có thứ tự. Chỉ tiến mốc khi các thay đổi trước đó đã được áp dụng hoặc đối soát. Một consumer đang chạy hoặc một bản ghi vừa đọc không đủ chứng minh độ mới.
- Có retry giới hạn, DLQ, replay, backfill theo batch và job đối soát. Contract xác định cả khóa event, version, lỗi và quyền internal API trước khi viết consumer.
- Giữ tên event `core.*` hiện có cho tới khi quyết định version contract; đổi tên service không tự động đổi tên event đã phát hành.

## 5. Chính sách phiên, khóa và thay đổi quyền

| Tình huống | Hành vi cam kết |
| --- | --- |
| Logout | Hoàn tất OIDC logout/revocation phù hợp, xóa token phía client; access token cũ vẫn có thể được API chấp nhận đến hết hạn. Nếu logout phía Keycloak lỗi, UI không tuyên bố đã kết thúc SSO thành công. |
| Khóa tại learner | Các request bắt đầu kiểm trạng thái sau khi transaction khóa commit bị chặn; request đang thực thi trước commit không được hứa hủy hồi tố. |
| Khóa tại service khác | Mục tiêu lan truyền ≤5 giây khi dependency khỏe, đo từ commit khóa đến mọi instance chặn request; kiểm tra riêng từng service. Mục tiêu 5 giây áp dụng khi hệ thống khỏe. Giới hạn độ cũ 30 giây quyết định thời điểm chuyển sang kiểm tra trực tiếp. |
| Projection quá cũ hoặc không xác minh được độ mới | Sau 30 giây hoặc ngay khi mất bằng chứng về độ mới, kiểm tra trực tiếp learner với timeout ngắn. Trả 503 nếu không lấy được trạng thái có thẩm quyền. Cảnh báo khi đồng bộ chậm hoặc lỗi. |
| Mở khóa/cấp role | Workflow có trạng thái PENDING/SUCCEEDED/FAILED. Không trả kết quả hoàn tất khi Keycloak chưa áp dụng; client nhận operation ID nếu bất đồng bộ. |
| Hạ quyền | Token cũ có thể mang role cũ tối đa thời gian còn lại đến exp cộng clock skew; logout mọi phiên không tự vô hiệu JWT đã phát ở Resource Server. |
| Quản trị nhạy cảm | Kiểm tra role/trạng thái hiện tại ở learner và chính sách MFA của phiên; không chỉ dựa vào role cũ trong JWT. Dependency lỗi thì từ chối thực thi. |

Access token cấu hình ban đầu 5 phút. Chốt clock skew hữu hạn và đo khoảng chấp nhận thực tế. Session idle/max, refresh rotation/reuse, remember-me và brute-force phải được version hóa trong realm, kiểm thử trên staging trước khi chốt giá trị production.

### Workflow quản trị bền vững

- Transaction learner ghi trạng thái yêu cầu, audit, outbox và tác vụ đồng bộ Keycloak; không chỉ dùng callback after-commit không lưu bền vững.
- Worker xử lý theo user/version, retry với backoff, idempotency và kiểm tra trạng thái mong muốn trước khi thực thi; không cho retry khóa cũ chạy sau mở khóa mới.
- Đối soát trường hợp Keycloak thực hiện thành công nhưng phản hồi bị mất. Không rollback mù dữ liệu nghiệp vụ chỉ vì timeout.
- Khóa/mở khóa, cấp/hạ role và reset OTP có phân quyền, audit, operation status và cảnh báo pending quá hạn.
- Chặn tự khóa/tự hạ quyền ngoài chính sách; bảo vệ ADMIN cuối cùng cả khi có request đồng thời.
- Reset MFA có quy trình xác minh người yêu cầu, audit và bắt đăng ký lại. Nâng TEACHER/ADMIN chưa hoàn tất MFA không được dùng thao tác đặc quyền.

## 6. Keycloak, MFA và gateway

- Pin image/version Keycloak và công cụ apply cấu hình sau kiểm tra tương thích; giữ bản khởi điểm trong manifest. Nâng phiên bản phải qua staging, theme test, migration DB và runbook phục hồi.
- Local có Keycloak/Postgres/Mailpit qua compose. Staging/production dùng image optimized; secret không nằm trong realm export/Git.
- Cấu hình issuer là hostname công khai; JWKS có thể tải qua endpoint nội bộ nhưng issuer validation vẫn giữ nguyên. Health/metrics không công khai.
- Realm as code bao gồm client PKCE, audience, role, scope, service client và flow. Import khi boot không được xem là cơ chế cập nhật realm đã tồn tại; cần apply idempotent, kiểm drift và diff trước deploy.
- Dùng luồng MFA phù hợp phiên bản Keycloak đã pin; không sao chép sơ đồ hai nhánh OTP có thể chạy đồng thời. Bật required action chỉ là một phần, phải chứng minh enforcement bằng test.
- Kiểm thử mật khẩu, Google first/subsequent login, SSO cookie, nâng quyền trong phiên đang mở, reset OTP và STUDENT tự bật. Kiểm chứng claim mức xác thực và enforcement ở API nhạy cảm; không chỉ ẩn nút trên UI.
- Google linking không tự ghép theo email; xác minh quyền sở hữu tài khoản hiện hữu trước liên kết. Secret Google do môi trường cung cấp.
- Theme JAR có version/checksum và bản tương thích Keycloak; backend đóng gói trong image. Có rollback artifact và email theme phù hợp.
- Gateway local và staging theo cùng bảng resource routing với production; Vite proxy không làm thay đổi hợp đồng URL. Backend vẫn xác thực/phân quyền dù request đã qua gateway.
- Chặn internal/admin/management path khỏi Internet; management chỉ qua mạng quản trị. Không cấu hình trusted proxy quá rộng.
- Rate limit riêng auth/API và có test cho người dùng chung NAT; giá trị là cấu hình ban đầu cần đo, không xem một IP là một người dùng.
- TLS, CSP và cookie được kiểm theo từng host/luồng OAuth. Production chỉ expose các cổng cần thiết; local khác secret/tài nguyên, không khác mô hình đường đi request.

## 7. Log, audit và vận hành

Security log cơ bản làm cùng nền security; stack local có thể triển khai song song với Keycloak, không chặn mọi luồng auth để chờ toàn bộ dashboard.

| Dữ liệu | Nơi lưu và quy tắc |
| --- | --- |
| Lỗi xác thực/phân quyền API | JSON application log → Alloy/Loki; mã reason có cấu trúc, fallback unknown; không phân loại chỉ bằng chuỗi exception. |
| Login/logout/MFA Keycloak | Event log → pipeline parse có fixture thật theo phiên bản; không mặc định trường event đã được tách JSON. |
| Khóa/role/reset MFA và nghiệp vụ | Audit DB bền vững, có actor, target, before/after an toàn, operation ID, correlation và kết quả. |
| Metric | Label hữu hạn: service, reason, outcome; không dùng UUID, IP, URL ID động. |
| Trace/correlation | Theo request và propagation nội bộ; không giả định một correlation ID tự nối browser login Keycloak với mọi API sau đó. |

- Mỗi lỗi được ghi một lần ở tầng chịu trách nhiệm, giữ HTTP/WWW-Authenticate và response contract đúng. Nội dung ra client không lộ chi tiết nhạy cảm.
- Log có user UUID chỉ sau khi JWT và mapping đã được xác minh; token sai hoặc login chưa xác định user không được gán danh tính suy đoán. Keycloak subject và UUID nội bộ cần ánh xạ khi điều tra được phép.
- Kiểm tra redaction cả Keycloak admin event representation; không bật details rộng rồi giả định log an toàn.
- Loki index label chỉ gồm tập hữu hạn như service/environment. IP/user/correlation dùng metadata hoặc parse khi truy vấn, truy cập có kiểm soát.
- Dashboard gồm login/error, 401/403, resolver latency, projection/outbox lag, DLQ, sync operation pending, Keycloak health, tài nguyên và lỗi hệ thống.
- Alert dựa trên tỷ lệ/ngưỡng đã đo hoặc synthetic login probe. Không coi không có login trong 30 phút là outage khi chưa có baseline lưu lượng.
- Cấu hình retention riêng cho audit, security events, Keycloak event store và Loki; 30 ngày chỉ là giá trị đề xuất, không là kết luận tuân thủ. Xác nhận yêu cầu dữ liệu cá nhân và quyền truy cập trước production.
- Backup Keycloak DB và learner DB; diễn tập restore, replay/backfill và đối soát identity trước mở lưu lượng lại. Tài liệu chỉ rõ RPO/RTO mục tiêu sau khi đo.
- Cấu hình tài nguyên/heap khởi điểm phải được kiểm bằng tải và soak; không suy ra production readiness chỉ từ mem_limit.

## 8. Danh sách task thực thi

Các mã NIT dưới đây là ticket trên Jira. Mỗi dòng cần có owner, estimate và liên kết phụ thuộc khi đưa vào Sprint.

| Task | Jira / phạm vi | Đầu ra và nghiệm thu | Phụ thuộc |
| --- | --- | --- | --- |
| T01 | NIT-195: hợp đồng bảo mật/ADR | Quyết định đã chốt tại mục 3–6. Dùng ma trận mục 10 làm đầu vào triển khai và nghiệm thu. | Không |
| T02 | NIT-152/NIT-154 | Shared validator/converter/annotation/AccessPolicy, fixture JWT, resolver typed-result, security error/log hook; CI đạt DoD hiện hành. | T01 |
| T03 | NIT-156 | Xác minh database/owner/app/Flyway, quyền tối thiểu trên môi trường thật; đối soát Jira. | Không |
| T04 | NIT-175/NIT-22; phần password NIT-21 | Keycloak/realm/clients/Mailpit, PKCE, issuer/JWKS, refresh/logout; realm apply lặp lại không phá dữ liệu. | T01–T03 |
| T05 | NIT-196: security log và metric | Filter/method security cùng contract, một event/lỗi, reason ổn định, redaction, MDC isolation. | T02 |
| T06 | Phần local NIT-165 | Alloy/Loki/Grafana và datasource; parse log Keycloak/app bằng fixture; truy vấn đã chạy thật. | T04, T05 |
| T07 | NIT-197: migration identity; hỗ trợ NIT-177 | Mở rộng users/oauth_accounts, backfill an toàn, unique iss/sub, giữ UUID; báo cáo dry-run và restore. | T01, T03, T04 |
| T08 | NIT-177 + NIT-198: `/me` | JIT transaction với outbox, concurrent-create test, email condition, bootstrap API và tài liệu tích hợp. | T02, T07 |
| T09 | Phần identity của NIT-159 | Schema event/internal API, versioning, producer/consumer contract test và fixture chạy CI. Thực hiện trước consumer. | T01, T07 |
| T10 | Mở rộng NIT-162 sang 3 service | Projection, consumer idempotent/version, invalidation nhiều instance, replay/backfill; đo propagation ≤5 giây khi khỏe, kiểm tra độ mới 30 giây và fallback. | T08, T09, T11 |
| T11 | NIT-178 | Internal lookup/contact, service principal/scope, timeout, lookup trạng thái hiện tại và scope riêng; user token hoặc sai audience bị chặn. | T04, T08, T09 |
| T12 | NIT-111 + NIT-199: durable admin sync | Lock/unlock/role/reset OTP; operation status, retry ordering, audit, reconciliation; bảo vệ ADMIN cuối cùng. | T08–T11 |
| T13 | NIT-24; hồi quy NIT-174 | Rà endpoint/annotation, tách principal, owner policy, 403/404; admin nhạy cảm kiểm quyền hiện tại. | T02, T10–T12 |
| T14 | NIT-163 + NIT-200: gateway local | Resource route registry, proxy/header, public/internal boundaries, rate limit và tài liệu frontend. Local làm sớm sau T04. | T04; hoàn thiện cùng T13 |
| T15 | NIT-201: MFA; phần liên quan NIT-21/NIT-23/NIT-25 | MFA trên password/Google/SSO/nâng quyền/reset, recovery an toàn, claim/enforcement và browser E2E. | T04, T12–T14 |
| T16 | NIT-176 | Contract artifact frontend, theme JAR/email, image version/rollback; smoke test trên bản Keycloak pin. | T04; nghiệm thu cùng T15 |
| T17 | Phần auth NIT-165/NIT-168/NIT-114/NIT-115 | Staging dashboards/alerts, audit search/retention, phân quyền log, backup/restore và runbook vận hành. | T06, T10–T15 |
| T18 | NIT-160/NIT-179 | Chuyển welcome email, tắt code auth cũ sau cutover; release sau mới drop dữ liệu đã hết phụ thuộc. | T08–T17, T19 đạt trước cutover |
| T19 | NIT-26; phần auth NIT-116/NIT-192; NIT-164 | Security E2E, fault/recovery, key rotation, tải/soak, cấu hình tài nguyên; lưu bằng chứng staging. Không đóng toàn bộ ticket rộng nếu mới xong auth. | Chạy liên tục; gate cuối sau T13–T17 |

Không tạo ticket projection mới trùng NIT-162. Tách subtask consumer theo service nếu cần giao việc/kiểm thử độc lập. Stack local, `/me`, migration và gateway là đầu ra riêng, không gộp thành một ticket lớn.

### Thứ tự triển khai

1. **T01 → T02**, đồng thời làm **T03**. Lấy quyết định trong Plan làm đầu vào cho shared security và test.
2. **T04 và T05** sau nền security. **T06** bắt đầu khi có log ứng dụng và Keycloak. Bắt đầu gateway local **T14** sau T04.
3. **T07 → T08 và T09**. Chạy thử migration giữ UUID, sau đó triển khai JIT và chốt hợp đồng event/API.
4. **T11 → T10 → T12 → T13**. Có internal lookup trước khi nghiệm thu projection và fallback. Sau đó hoàn thiện quản trị, RBAC và quyền tài nguyên.
5. Hoàn thiện **T14**, rồi nghiệm thu **T15 và T16**. Theme có thể chuẩn bị từ sau T04.
6. **T17 → cổng nghiệm thu T19 → T18**. Chạy test T19 xuyên suốt. Chuẩn bị email của T18 sớm và nghiệm thu trước cutover. Gỡ code auth cũ sau cutover, rồi drop schema ở release sau.

## 9. Giai đoạn và cổng nghiệm thu

| Giai đoạn | Task chính | Điều kiện chuyển bước |
| --- | --- | --- |
| A — Nền và hợp đồng | T01–T03, T05 | Chính sách nhất quán; shared security test/CI đạt; baseline được ghi nhận. |
| B — Keycloak và chuyển đổi identity | T04, T06–T09; local T14 | PKCE/logout chạy thật; migration dry-run giữ UUID; contract/JIT đạt. |
| C — Đồng bộ và quyền | T10–T13 | Projection phục hồi được; admin sync bền vững; test quyền và thời gian khóa đạt. |
| D — Luồng người dùng đầy đủ | T14–T16 | Browser/Google/SSO MFA, recovery và theme đạt; gateway không lộ internal endpoint. |
| E — Staging và cutover | T17, T19, phần bỏ code của T18 | Có bằng chứng E2E, lỗi/phục hồi, restore, alert, resource/soak; runbook và người chịu trách nhiệm vận hành. |
| F — Contract schema | Phần drop schema T18 | Release sau, hết phụ thuộc code/data, quan sát ổn định và có phục hồi đã diễn tập. |

Khi sắp Sprint, kéo phần contract identity của NIT-159 lên trước projection. Chỉ kéo phần auth cần thiết của các ticket audit/soak về đợt này; không mặc định kéo toàn bộ phạm vi các Sprint sau.

## 10. Bộ nghiệm thu bắt buộc

| Nhóm | Ca kiểm thử và kết quả |
| --- | --- |
| Đăng ký/JIT | User chưa xác minh không bootstrap được; user đã xác minh có UUID ổn định; `/me` đồng thời chỉ tạo một hồ sơ; tài khoản legacy không mất dữ liệu/không tự ghép bằng email. |
| JWT | Thiếu/hết hạn/sai chữ ký/iss/aud/loại token/subject bị 401 ở 4 service; test exp/nbf và clock skew theo cấu hình. |
| Public | Không token gọi public được; bearer sai trả kết quả đúng contract; protected endpoint không token luôn 401. |
| Phiên | PKCE thực tế, refresh rotation/reuse, logout và SSO; xác nhận rõ khả năng dùng access token cũ tới exp cộng skew. |
| Quyền | STUDENT gọi teacher/admin bị 403; tài nguyên người khác trả 404; ADMIN đọc/sửa đúng policy; user token không gọi internal, service token không gọi user/admin API. |
| Khóa | Learner chặn request kiểm tra sau commit; đo 3 service và nhiều instance ≤5 giây khi khỏe; cache race không hồi sinh ACTIVE. |
| Dependency lỗi | Dừng broker hoặc tạo backlog. Sau 30 giây hoặc khi mất bằng chứng độ mới, xác nhận fallback learner. Dừng tiếp learner và xác nhận 503. Restart worker và xác nhận tác vụ quản trị được tiếp tục. |
| Event | Trùng/đảo thứ tự/mất event, replay và backfill không ghi đè version mới; recovery hội tụ đúng trạng thái. |
| Admin | Keycloak thành công nhưng timeout; retry khóa cũ sau mở khóa; thay đổi ADMIN đồng thời; không mất ADMIN cuối cùng. |
| MFA | TEACHER/ADMIN mới và cũ, Google, SSO, nâng quyền, reset OTP; không bỏ qua/không hỏi lặp OTP; API nhạy cảm kiểm đúng mức xác thực. |
| Recovery | Quên mật khẩu, link hết hạn/dùng lại và reset MFA theo chính sách; không lộ tài khoản qua response. |
| Gateway | Public internal/admin/management bị chặn; không spoof client IP; rate limit có 429 và không phá callback/refresh hợp lệ. |
| Log/audit | Một event/lỗi, không secret/PII ngoài chính sách; MDC không rò; parser Keycloak đúng; audit quản trị đủ actor/target/operation/outcome. |
| Vận hành | Alert kích hoạt thử, synthetic auth probe, key rotation, backup/restore và projection rebuild; tải/soak 24h theo phạm vi auth trên hạ tầng đại diện. |
| Cutover | Route/code auth cũ đã tắt, người dùng cũ liên kết đúng, email mới không gửi trùng; drop schema chỉ ở release sau. |

Mỗi kết quả lưu kèm SHA code/config/image, môi trường, thời điểm, bước tái hiện, kết quả thực tế và người xác nhận. Mock JWT không thay thế browser/Keycloak E2E; soak auth không thay thế soak toàn dự án.

## 11. Cutover và loại bỏ auth cũ

1. Release mở rộng schema, liên kết identity và chạy dry-run/backfill; code cũ vẫn đọc được dữ liệu cần thiết.
2. Kiểm chứng tài khoản cũ, browser flow, MFA, quyền, log và phục hồi trên staging; chốt runbook cutover.
3. Chuyển client sang Keycloak, tắt route/feature auth cũ có kiểm soát; theo dõi lỗi và dữ liệu, chuyển email sang notification có deduplication.
4. Release bỏ code credential/registration/verification cũ. Giữ schema trong thời gian quan sát; không vận hành hai nguồn quản lý mật khẩu song song ngoài kế hoạch chuyển đổi rõ ràng.
5. Release sau mới drop `refresh_tokens`, `password_reset_tokens`, `email_verification_tokens`, role/credential cũ sau khi kiểm kê phụ thuộc. Dữ liệu role và audit lịch sử chỉ xóa khi đủ điều kiện retention; không drop `user_roles` khi code còn đọc cho kiểm quyền hiện tại.

Rollback sau khi có dữ liệu mới phải theo runbook đã diễn tập; không restore DB cũ mù hoặc bật lại auth mật khẩu cũ trong khi credential đã thay đổi ở Keycloak.

## 12. Tham số cần chốt trước production

- Thời gian phiên/refresh, clock skew và brute-force; chính sách MFA cho thao tác nhạy cảm.
- Ngưỡng cảnh báo operation pending, timeout và năng lực dự phòng của learner khi nhiều service cùng fallback.
- Retention/quyền xem dữ liệu cá nhân, cơ chế đồng ý cho người dùng chưa thành niên với chủ sản phẩm.
- Kênh nhận cảnh báo, người trực, quyền truy cập mạng quản trị, RPO/RTO và ngân sách tài nguyên.
- Phiên bản image/tool, prefix routing, hợp đồng theme và lịch giao artifact frontend.

Các tham số này là cấu hình/policy cần nghiệm thu, không làm thay đổi các quyết định kiến trúc D1–D12.

## 13. Tài liệu tham chiếu

- [Spring Security — JWT Resource Server](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
- [Keycloak — OpenID Connect endpoints và logout](https://www.keycloak.org/securing-apps/oidc-layers)
- Tài liệu repository: `documentation/docs/vi/developer/security/authentication-and-authorization.md`; cập nhật bản tiếng Anh khi implementation được nghiệm thu.

Bản này thay thế nội dung kế hoạch ngày 14/12/2026 đã cung cấp để review. Mapping Jira đã được đồng bộ theo epic NIT-3. Thứ tự triển khai nằm ở mục 8.
