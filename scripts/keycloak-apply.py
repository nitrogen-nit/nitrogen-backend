#!/usr/bin/env python3
"""Áp cấu hình bảo mật trong nitrogen-realm.json vào realm đã tồn tại.

Keycloak chỉ đọc file realm khi realm chưa có, nên sửa file không đổi realm đang chạy.
Mặc định chỉ in khác biệt; thêm --apply để ghi. Chạy lại nhiều lần không đổi thêm gì.
Không xoá gì, không đụng tới người dùng, client secret hay SMTP.

  KEYCLOAK_ADMIN_USERNAME=... KEYCLOAK_ADMIN_PASSWORD=... scripts/keycloak-apply.py [--apply]
"""
import argparse
import json
import os
import pathlib
import sys
import urllib.error
import urllib.parse
import urllib.request

REALM_FILE = pathlib.Path(__file__).parent.parent / "infra/keycloak/realms/nitrogen-realm.json"
SETTINGS = [
    "resetPasswordAllowed", "passwordPolicy", "bruteForceProtected", "permanentLockout", "failureFactor",
    "waitIncrementSeconds", "maxFailureWaitSeconds", "maxDeltaTimeSeconds", "eventsEnabled", "eventsExpiration",
    "eventsListeners",
    "adminEventsEnabled", "adminEventsDetailsEnabled", "revokeRefreshToken", "refreshTokenMaxReuse",
    "accessTokenLifespan", "ssoSessionIdleTimeout", "ssoSessionMaxLifespan", "browserFlow", "resetCredentialsFlow",
]


class Keycloak:
    def __init__(self, url, realm, username, password):
        self.base = f"{url}/admin/realms/{realm}"
        form = urllib.parse.urlencode({
            "grant_type": "password", "client_id": "admin-cli", "username": username, "password": password})
        request = urllib.request.Request(
            f"{url}/realms/master/protocol/openid-connect/token", form.encode())
        with urllib.request.urlopen(request, timeout=10) as response:
            self.token = json.load(response)["access_token"]

    def call(self, method, path, body=None):
        request = urllib.request.Request(self.base + path, method=method, headers={
            "Authorization": f"Bearer {self.token}", "Content-Type": "application/json"},
            data=None if body is None else json.dumps(body).encode())
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                content = response.read()
                return json.loads(content) if content else None
        except urllib.error.HTTPError as error:
            if method == "GET" and error.code == 404:
                return None
            sys.exit(f"{method} {path}: HTTP {error.code} {error.read().decode()[:300]}")


def quote(value):
    return urllib.parse.quote(value, safe="")


class Applier:
    def __init__(self, keycloak, realm, apply):
        self.kc, self.realm, self.write, self.changes = keycloak, realm, apply, 0

    def change(self, message):
        self.changes += 1
        print(("ÁP DỤNG  " if self.write else "KHÁC     ") + message)
        return self.write

    def roles(self):
        for role in self.realm["roles"]["realm"]:
            name = role["name"]
            if self.kc.call("GET", f"/roles/{quote(name)}") is None and self.change(f"tạo role {name}"):
                self.kc.call("POST", "/roles", {"name": name, "description": role.get("description")})
        for role in self.realm["roles"]["realm"]:
            wanted = set(role.get("composites", {}).get("realm", []))
            path = f"/roles/{quote(role['name'])}/composites"
            missing = wanted - {item["name"] for item in self.kc.call("GET", path + "/realm") or []}
            if missing and self.change(f"role {role['name']} gồm thêm {sorted(missing)}"):
                self.kc.call("POST", path, [self.kc.call("GET", f"/roles/{quote(name)}") for name in missing])

    def client_id(self, name):
        found = self.kc.call("GET", f"/clients?clientId={quote(name)}")
        return found[0]["id"] if found else None

    def clients(self):
        for client in self.realm["clients"]:
            name = client["clientId"]
            if self.client_id(name) is None and self.change(f"tạo client {name} (Keycloak tự sinh secret)"):
                self.kc.call("POST", "/clients", client)

    def service_accounts(self):
        for user in self.realm["users"]:
            client = self.client_id(user["serviceAccountClientId"])
            account = self.kc.call("GET", f"/clients/{client}/service-account-user") if client else None
            for owner, wanted in user["clientRoles"].items():
                owner_id = self.client_id(owner)
                path = f"/users/{account['id']}/role-mappings/clients/{owner_id}" if account else None
                missing = set(wanted) - {item["name"] for item in (self.kc.call("GET", path) if path else [])}
                if missing and self.change(f"{user['username']} được cấp {owner}: {sorted(missing)}"):
                    self.kc.call("POST", path, [
                        self.kc.call("GET", f"/clients/{owner_id}/roles/{quote(name)}") for name in missing])

    def flows(self):
        existing = {flow["alias"] for flow in self.kc.call("GET", "/authentication/flows")}
        for flow in self.realm["authenticationFlows"]:
            if not flow["topLevel"]:
                continue
            if flow["alias"] not in existing:
                if self.change(f"tạo luồng đăng nhập '{flow['alias']}'"):
                    self.kc.call("POST", "/authentication/flows", {
                        key: flow[key] for key in ("alias", "description", "providerId", "topLevel", "builtIn")})
                    self.executions(flow["alias"])
            elif self.actual(flow["alias"]) != self.expected(flow["alias"]):
                sys.exit(f"Luồng '{flow['alias']}' trong realm khác file. Xoá hoặc sửa tay rồi chạy lại.")

    def flow(self, alias):
        return next(flow for flow in self.realm["authenticationFlows"] if flow["alias"] == alias)

    def config(self, alias):
        return next(item for item in self.realm["authenticatorConfig"] if item["alias"] == alias)

    def executions(self, parent):
        path = f"/authentication/flows/{quote(parent)}/executions"
        for step in self.flow(parent)["authenticationExecutions"]:
            before = {item["id"] for item in self.kc.call("GET", path)}
            if step["authenticatorFlow"]:
                child = self.flow(step["flowAlias"])
                self.kc.call("POST", path + "/flow", {
                    "alias": child["alias"], "description": child["description"], "type": "basic-flow"})
            else:
                self.kc.call("POST", path + "/execution", {"provider": step["authenticator"]})
            created = next(item for item in self.kc.call("GET", path) if item["id"] not in before)
            self.kc.call("PUT", path, {**created, "requirement": step["requirement"], "priority": step["priority"]})
            if "authenticatorConfig" in step:
                self.kc.call("POST", f"/authentication/executions/{created['id']}/config",
                             self.config(step["authenticatorConfig"]))
            if step["authenticatorFlow"]:
                self.executions(step["flowAlias"])

    def expected(self, alias, level=0):
        steps = []
        for step in self.flow(alias)["authenticationExecutions"]:
            name = step["flowAlias"] if step["authenticatorFlow"] else step["authenticator"]
            config = step.get("authenticatorConfig")
            steps.append((level, name, step["requirement"], self.config(config)["config"] if config else None))
            if step["authenticatorFlow"]:
                steps += self.expected(name, level + 1)
        return steps

    def actual(self, alias):
        steps = []
        for step in self.kc.call("GET", f"/authentication/flows/{quote(alias)}/executions"):
            config = step.get("authenticationConfig")
            steps.append((step["level"], step["displayName"] if step.get("authenticationFlow") else step["providerId"],
                          step["requirement"],
                          self.kc.call("GET", f"/authentication/config/{config}")["config"] if config else None))
        return steps

    def settings(self):
        current = self.kc.call("GET", "")
        wanted = {key: self.realm[key] for key in SETTINGS if current.get(key) != self.realm[key]}
        for key, value in wanted.items():
            self.change(f"{key}: {current.get(key)!r} -> {value!r}")
        if wanted and self.write:
            self.kc.call("PUT", "", wanted)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--url", default="http://localhost:8180")
    parser.add_argument("--apply", action="store_true")
    options = parser.parse_args()
    realm = json.loads(REALM_FILE.read_text())
    try:
        username, password = os.environ["KEYCLOAK_ADMIN_USERNAME"], os.environ["KEYCLOAK_ADMIN_PASSWORD"]
    except KeyError as missing:
        sys.exit(f"Thiếu biến môi trường {missing}")

    applier = Applier(Keycloak(options.url, realm["realm"], username, password), realm, options.apply)
    applier.roles()
    applier.clients()
    applier.service_accounts()
    applier.flows()
    # Sau cùng: browserFlow chỉ gán được khi luồng đã có.
    applier.settings()
    if not applier.changes:
        print("Realm đã khớp với file.")
    elif not options.apply:
        print(f"{applier.changes} khác biệt. Chạy lại với --apply để ghi.")


if __name__ == "__main__":
    main()
