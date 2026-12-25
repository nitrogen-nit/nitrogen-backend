#!/usr/bin/env bash
# Kiểm chứng chính sách đăng nhập của realm nitrogen (IDN-03): password policy,
# khóa tạm do brute-force, mở khóa và log event không chứa mật khẩu.
#
# Chạy trên container Keycloak tạm với DB nhúng và cổng ngẫu nhiên, dùng image, biến log
# và realm trong repo. Không đụng tới Keycloak/PostgreSQL local; container tự xóa khi xong.
#
# Cách dùng: ./scripts/verify-keycloak-login-policy.sh
set -euo pipefail

cd "$(dirname "$0")/.."

for tool in docker python3; do
  command -v "$tool" >/dev/null || { echo "Missing required tool: $tool" >&2; exit 2; }
done

exec python3 - <<'PY'
import base64, hashlib, html, json, re, secrets, subprocess, sys, time
import urllib.error, urllib.parse, urllib.request
from pathlib import Path

REALM = json.loads(Path("infra/keycloak/realms/nitrogen-realm.json").read_text())
NAME = "nitrogen-keycloak-verify-" + secrets.token_hex(4)
ADMIN_PW = "Admin-" + secrets.token_hex(12)
GOOD_PW = "Good-" + secrets.token_hex(12)
BAD_PW = "Bad-" + secrets.token_hex(12)
SUCCESS_LEVEL = "KC_SPI_EVENTS_LISTENER__JBOSS_LOGGING__SUCCESS_LEVEL"
REDIRECT = "http://localhost:5173/auth/callback"
SPACING = 1.3   # > quickLoginCheckMilliSeconds (mặc định 1 giây)
failures = 0
base = ""


def run(*cmd, check=True):
    r = subprocess.run(cmd, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    if check and r.returncode:
        raise RuntimeError(f"{cmd[0]} {cmd[1]} failed:\n{r.stdout[-3000:]}")
    return r.stdout


def check(label, ok, detail=""):
    global failures
    failures += not ok
    print(("PASS  " if ok else "FAIL  ") + label + (f"  -> {detail}" if not ok else ""), flush=True)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


opener = urllib.request.build_opener(NoRedirect)


def http(method, url, data=None, headers=None):
    req = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
    try:
        r = opener.open(req, timeout=20)
    except urllib.error.HTTPError as e:
        r = e
    return r.status, r.headers, r.read().decode()


def form(values):
    return urllib.parse.urlencode(values).encode()


def admin(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    return http(method, f"{base}/admin/realms/nitrogen{path}", data,
                {"Authorization": f"Bearer {token}", "Content-Type": "application/json"})


def set_password(user_id, password):
    status, _, body = admin("PUT", f"/users/{user_id}/reset-password",
                            {"type": "password", "value": password, "temporary": False})
    return status, body


def create_user(name, password=None):
    status, headers, body = admin("POST", "/users", {
        "username": name, "email": f"{name}@example.test", "emailVerified": True,
        "enabled": True, "firstName": "Test", "lastName": "User"})
    if status != 201:
        raise RuntimeError(f"create user {name}: {status} {body}")
    user_id = headers["Location"].rsplit("/", 1)[-1]
    if password:
        status, body = set_password(user_id, password)
        if status != 204:
            raise RuntimeError(f"set password {name}: {status} {body}")
    return user_id


def login(username, password):
    """Đăng nhập như trình duyệt (Authorization Code + PKCE). Trả "OK" hoặc thông báo lỗi."""
    challenge = base64.urlsafe_b64encode(hashlib.sha256(b"v" * 50).digest()).rstrip(b"=").decode()
    _, headers, page = http("GET", f"{base}/realms/nitrogen/protocol/openid-connect/auth?" + form({
        "client_id": "nitrogen-web", "response_type": "code", "scope": "openid", "state": "s",
        "redirect_uri": REDIRECT, "code_challenge": challenge,
        "code_challenge_method": "S256"}).decode())
    action = re.search(r'<form[^>]*action="([^"]+)"', page)
    if not action:
        raise RuntimeError("login form not found")
    cookies = "; ".join(c.split(";")[0] for c in headers.get_all("Set-Cookie") or [])
    status, headers, page = http("POST", html.unescape(action[1]),
                                 form({"username": username, "password": password}),
                                 {"Cookie": cookies})
    if status == 302 and headers.get("Location", "").startswith(REDIRECT) and "code=" in headers["Location"]:
        return "OK"
    error = re.search(r'id="input-error[^>]*>(.*?)</(?:span|div)>', page, re.S)
    text = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", error[1])).strip() if error else ""
    return text or f"unexpected response {status}"


def locked(user_id, expect):
    """Keycloak đếm lần sai bất đồng bộ nên chờ ngắn tới trạng thái mong đợi."""
    for _ in range(20):
        state = json.loads(admin("GET", f"/attack-detection/brute-force/users/{user_id}")[2])
        if state["disabled"] == expect:
            break
        time.sleep(0.1)
    return state["disabled"]


def fail_logins(username, count):
    for _ in range(count):
        login(username, BAD_PW)
        time.sleep(SPACING)


try:
    service = json.loads(run("docker", "compose", "-f", "compose.local.yml", "config",
                             "--format", "json"))["services"]["keycloak"]
    level = service["environment"].get(SUCCESS_LEVEL)
    root = Path.cwd() / "infra/keycloak"
    print(f"Starting {service['image']} ...", flush=True)
    run("docker", "run", "-d", "--name", NAME, "-p", "127.0.0.1::8080",
        "-e", "KC_BOOTSTRAP_ADMIN_USERNAME=admin", "-e", f"KC_BOOTSTRAP_ADMIN_PASSWORD={ADMIN_PW}",
        *(["-e", f"{SUCCESS_LEVEL}={level}"] if level else []),
        "-v", f"{root}/realms:/opt/keycloak/data/import:ro",
        "-v", f"{root}/password-blacklists:/opt/keycloak/data/password-blacklists:ro",
        service["image"], "start-dev", "--import-realm")
    base = "http://" + run("docker", "port", NAME, "8080/tcp").split()[0]

    deadline = time.time() + 180
    while True:
        try:
            if http("GET", f"{base}/realms/nitrogen")[0] == 200:
                break
        except OSError:
            pass
        if run("docker", "inspect", "-f", "{{.State.Running}}", NAME).strip() != "true" or time.time() > deadline:
            raise RuntimeError("Keycloak did not start:\n" + run("docker", "logs", "--tail", "30", NAME))
        time.sleep(1)

    token = json.loads(http("POST", f"{base}/realms/master/protocol/openid-connect/token", form({
        "grant_type": "password", "client_id": "admin-cli",
        "username": "admin", "password": ADMIN_PW}))[2])["access_token"]

    print("\nPassword policy")
    uid = create_user("policy.user")
    blacklisted = Path("infra/keycloak/password-blacklists/common-passwords.txt").read_text().split()
    sample = next(p for p in blacklisted if len(p) >= 12 and p.upper() != p)
    for label, password, error in [
        ("too short", "Ab1-" + "x" * 7, "invalidPasswordMinLengthMessage"),
        ("too long", "x" * 129, "invalidPasswordMaxLengthMessage"),
        ("equal to username", "policy.user", None),
        ("equal to email", "policy.user@example.test", "invalidPasswordNotEmailMessage"),
        ("common password", sample, "invalidPasswordBlacklistedMessage"),
        ("common password, other case", sample.upper(), "invalidPasswordBlacklistedMessage"),
    ]:
        if error is None:   # username đủ dài để không bị luật độ dài chặn trước
            long_uid = create_user("policy.long.username")
            status, body = set_password(long_uid, "policy.long.username")
            error = "invalidPasswordNotUsernameMessage"
        else:
            status, body = set_password(uid, password)
        check(f"rejects password: {label}", status == 400 and error in body, f"{status} {body}")
    for label, password in [("64 characters", "y" * 64), ("valid", GOOD_PW)]:
        status, body = set_password(uid, password)
        check(f"accepts password: {label}", status == 204, f"{status} {body}")

    limit = REALM["failureFactor"]
    print(f"\nTemporary lockout (limit {limit}, wait {REALM['waitIncrementSeconds']}s)")
    uid = create_user("lock.user", GOOD_PW)
    check("correct password signs in", login("lock.user", GOOD_PW) == "OK")
    fail_logins("lock.user", limit - 1)
    check(f"not locked after {limit - 1} failures", not locked(uid, False))
    wrong = login("lock.user", BAD_PW)
    check(f"locked after {limit} failures", locked(uid, True))
    blocked = login("lock.user", GOOD_PW)
    check("locked account cannot sign in with the correct password", blocked != "OK")
    sessions = json.loads(admin("GET", f"/users/{uid}/sessions")[2])
    check("locked account gets no new session", len(sessions) == 1, f"{len(sessions)} sessions, expected 1")
    unknown = login("no.such.user", BAD_PW)
    check("same error for wrong password, locked and unknown user",
          wrong == blocked == unknown and "unexpected" not in wrong, f"{wrong!r} / {blocked!r} / {unknown!r}")
    status = admin("DELETE", f"/attack-detection/brute-force/users/{uid}")[0]
    check("admin unlock allows sign-in", status == 204 and login("lock.user", GOOD_PW) == "OK")

    # Rút ngắn thời gian khóa chỉ trên container tạm để không phải chờ hết thời gian thật.
    status = admin("PUT", "", {"waitIncrementSeconds": 5})[0]
    uid = create_user("expiry.user", GOOD_PW)
    fail_logins("expiry.user", limit)
    was_locked = locked(uid, True) and login("expiry.user", GOOD_PW) != "OK"
    time.sleep(6)
    check("sign-in works again after the lock expires (shortened to 5s)",
          status == 204 and was_locked and login("expiry.user", GOOD_PW) == "OK", f"was locked: {was_locked}")

    print("\nEvent log")
    time.sleep(1)
    log = run("docker", "logs", NAME)
    events = [line for line in log.splitlines() if "[org.keycloak.events]" in line and 'realmName="nitrogen"' in line]
    for kind in ("LOGIN", "LOGIN_ERROR", "USER_DISABLED_BY_TEMPORARY_LOCKOUT"):
        check(f"logs {kind}", any(f' type="{kind}"' in line for line in events))
    check("log contains no password", not any(p in log for p in (GOOD_PW, BAD_PW, ADMIN_PW)))
    print("NOTE  the username field is logged as typed; it can contain an email address")
except Exception as e:
    failures += 1
    print(f"ERROR {e}", file=sys.stderr)
finally:
    run("docker", "rm", "-f", "-v", NAME, check=False)

print(f"\n{'FAILED: ' + str(failures) if failures else 'All checks passed'}")
sys.exit(1 if failures else 0)
PY
