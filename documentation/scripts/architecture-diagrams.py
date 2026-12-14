"""Sinh sơ đồ SVG cho trang Thiết kế hệ thống (vi, en).

Chạy từ gốc repository: python3 documentation/scripts/architecture-diagrams.py
Sơ đồ dùng khung vuông góc và đường nối chỉ gồm đoạn ngang, dọc.
"""
import os, html
from pathlib import Path
FONT = "Inter, 'Segoe UI', Roboto, Arial, sans-serif"
INK = "#111827"; QUIET = "#4b5563"; EDGE = "#1f2937"
class D:
    def __init__(self, w, h):
        self.w, self.h, self.el = w, h, []
    def t(self, x, y, s, size=13, weight=400, anchor="start", fill=INK, italic=False):
        st = ' font-style="italic"' if italic else ''
        self.el.append(f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" text-anchor="{anchor}" fill="{fill}"{st}>{html.escape(s)}</text>')
    @staticmethod
    def hh(lines=(), stereo=None):
        return 22 + (17 if stereo else 0) + 20 + 17 * len(lines) - 4
    def box(self, x, y, w, h, title, lines=(), stereo=None, fill="#ffffff", dashed=False, align="middle", title_size=14, stroke=EDGE, sw=1.5):
        if h is None:
            h = D.hh(lines, stereo) + 10
        da = ' stroke-dasharray="6 4"' if dashed else ''
        self.el.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{fill}" stroke="{stroke}" stroke-width="{sw}"{da}/>')
        cx = x + w/2 if align == "middle" else x + 14
        ty = y + 22
        if stereo:
            self.t(cx, ty, f"«{stereo}»", 11, 400, align if align=="middle" else "start", QUIET); ty += 17
        self.t(cx, ty, title, title_size, 600, align if align=="middle" else "start"); ty += 20
        for ln in lines:
            self.t(cx, ty, ln, 12, 400, align if align=="middle" else "start", QUIET); ty += 17
    def line(self, pts, arrow=True, dashed=False, both=False):
        d = "M" + " L".join(f"{x} {y}" for x, y in pts)
        da = ' stroke-dasharray="6 4"' if dashed else ''
        me = ' marker-end="url(#a)"' if arrow else ''
        ms = ' marker-start="url(#a)"' if both else ''
        self.el.append(f'<path d="{d}" fill="none" stroke="{EDGE}" stroke-width="1.5"{da}{me}{ms}/>')
    def svg(self, title):
        head = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {self.w} {self.h}" width="{self.w}" height="{self.h}" '
                f'role="img" aria-label="{html.escape(title)}" font-family="{FONT}">'
                f'<title>{html.escape(title)}</title>'
                '<defs><marker id="a" viewBox="0 0 10 10" refX="10" refY="5" markerWidth="8" markerHeight="8" orient="auto-start-reverse">'
                f'<path d="M0 0 L10 5 L0 10 Z" fill="{EDGE}"/></marker></defs>'
                f'<rect width="{self.w}" height="{self.h}" fill="#ffffff"/>')
        return head + "".join(self.el) + "</svg>\n"

L = {
 'vi': dict(
  c_title="Thiết kế tổng thể: client, Keycloak, bốn service, PostgreSQL và RabbitMQ",
  client="Client", client_st="web, mobile, Swagger UI", client_l=["Vue SPA, Postman"],
  kc_st="identity provider", kc_l=["OIDC, realm nitrogen", "Database: keycloak_db"],
  oidc="OIDC: đăng nhập (PKCE)",
  backend="Nitrogen backend: 4 service Spring Boot",
  learner_l=["identity, administration", "progress, flashcard"],
  authoring_l=["curriculum, chemistry", "content, assessment", "examination, simulation"],
  delivery_l=["practice"], notif_l=["email", "chỉ nhận event"],
  rest="REST/JSON + Bearer token", jwks="JWKS (cache theo kid)",
  pg_l=["learner_db, authoring_db,", "delivery_db, notification_db"], jdbc="JDBC: mỗi service một database",
  mq_st="message broker", mq_l=["exchange nitrogen.events.v1"], amqp="AMQP: event qua outbox",
  d_title="Triển khai local bằng Docker Compose",
  host="Máy developer", browser="Trình duyệt / Postman", compose="Docker Compose, network nitrogen-local",
  http="HTTP 127.0.0.1:8081–8084, :8180",
  m_title="Mô hình dữ liệu: mỗi service một database, tham chiếu chéo là UUID không có khoá ngoại",
  only_schema="chỉ có schema", kc_db="Do Keycloak quản lý",
  ref1=["user_id → users.id", "(UUID, không FK)"], ref2=["origin_id, *_version_id", "(UUID, không FK)"],
  s_title="Kiến trúc bên trong một service",
  svc="Một service (ví dụ delivery)", web_l=["@RestController, DTO", "annotation quyền"],
  service_l=["@Transactional, AccessPolicy", "OutboxApi.append"], repo_l=["Spring Data JPA, entity"],
  pg_svc="PostgreSQL", pg_svc_l=["database riêng của service"],
  lib="nitrogen-platform", sec_l=["JWT, AccountResolver"], out_l=["outbox, publisher, consumer"],
  per_l=["JPA auditing, Flyway"], obs_l=["log JSON, correlationId, metric"],
  uses="dùng",
  e_title="Luồng event: outbox trong transaction, publisher, RabbitMQ, consumer idempotent",
  tx="Use case nghiệp vụ", tx_st="transaction", tx_l=["bảng nghiệp vụ", "+ outbox_events (PENDING)", "cùng một commit"],
  pub_l=["profile web", "lease, SKIP LOCKED"], read_outbox="đọc outbox",
  publish="publish + confirm", exch_st="topic exchange",
  route="routing key", queue="Queue của consumer", queue_st="quorum queue",
  cons_l=["profile worker", "manual ack"], deliver="deliver",
  pm="Database của consumer", pm_l=["processed_messages", "+ side effect, cùng transaction"],
  write="ghi", reject="reject", dlq_l=["nitrogen.dead-letter.v1", "→ nitrogen.events.dlq.v1"],
 ),
 'en': dict(
  c_title="Top-level design: client, Keycloak, four services, PostgreSQL and RabbitMQ",
  client="Client", client_st="web, mobile, Swagger UI", client_l=["Vue SPA, Postman"],
  kc_st="identity provider", kc_l=["OIDC, realm nitrogen", "Database: keycloak_db"],
  oidc="OIDC: sign-in (PKCE)",
  backend="Nitrogen backend: 4 Spring Boot services",
  learner_l=["identity, administration", "progress, flashcard"],
  authoring_l=["curriculum, chemistry", "content, assessment", "examination, simulation"],
  delivery_l=["practice"], notif_l=["email", "consumes events only"],
  rest="REST/JSON + Bearer token", jwks="JWKS (cached by kid)",
  pg_l=["learner_db, authoring_db,", "delivery_db, notification_db"], jdbc="JDBC: one database per service",
  mq_st="message broker", mq_l=["exchange nitrogen.events.v1"], amqp="AMQP: events via outbox",
  d_title="Local deployment with Docker Compose",
  host="Developer machine", browser="Browser / Postman", compose="Docker Compose, network nitrogen-local",
  http="HTTP 127.0.0.1:8081–8084, :8180",
  m_title="Data model: one database per service, cross-service references are UUIDs without foreign keys",
  only_schema="schema only", kc_db="Managed by Keycloak",
  ref1=["user_id → users.id", "(UUID, no FK)"], ref2=["origin_id, *_version_id", "(UUID, no FK)"],
  s_title="Inside one service",
  svc="One service (e.g. delivery)", web_l=["@RestController, DTO", "permission annotations"],
  service_l=["@Transactional, AccessPolicy", "OutboxApi.append"], repo_l=["Spring Data JPA, entities"],
  pg_svc="PostgreSQL", pg_svc_l=["the service's own database"],
  lib="nitrogen-platform", sec_l=["JWT, AccountResolver"], out_l=["outbox, publisher, consumer"],
  per_l=["JPA auditing, Flyway"], obs_l=["JSON logs, correlationId, metrics"],
  uses="uses",
  e_title="Event flow: outbox in the transaction, publisher, RabbitMQ, idempotent consumer",
  tx="Business use case", tx_st="transaction", tx_l=["business tables", "+ outbox_events (PENDING)", "one commit"],
  pub_l=["web profile", "lease, SKIP LOCKED"], read_outbox="read outbox",
  publish="publish + confirm", exch_st="topic exchange",
  route="routing key", queue="Consumer queue", queue_st="quorum queue",
  cons_l=["worker profile", "manual ack"], deliver="deliver",
  pm="Consumer database", pm_l=["processed_messages", "+ side effect, one transaction"],
  write="write", reject="reject", dlq_l=["nitrogen.dead-letter.v1", "→ nitrogen.events.dlq.v1"],
 )}

SOFT = "#f3f4f6"; PANEL = "#f9fafb"

def components(l):
    d = D(960, 460)
    d.box(40, 30, 280, 86, l['client'], l['client_l'], l['client_st'])
    d.box(620, 30, 300, 86, "Keycloak", l['kc_l'], l['kc_st'], fill=SOFT)
    d.line([(320, 73), (620, 73)]); d.t(470, 65, l['oidc'], 12, 400, "middle", QUIET)
    d.box(40, 170, 880, 150, "", (), None, fill=PANEL)
    d.t(56, 192, l['backend'], 13, 600)
    xs = [60, 275, 490, 705]; names = ["learner :8081", "authoring :8082", "delivery :8083", "notification :8084"]
    lines = [l['learner_l'], l['authoring_l'], l['delivery_l'], l['notif_l']]
    for x, n, ln in zip(xs, names, lines):
        d.box(x, 208, 195, 94, n, ln)
    d.line([(180, 116), (180, 170)]); d.t(188, 148, l['rest'], 12, 400, "start", QUIET)
    d.line([(770, 116), (770, 170)], dashed=True); d.t(762, 148, l['jwks'], 12, 400, "end", QUIET)
    d.box(40, 370, 400, 72, "PostgreSQL 16", l['pg_l'], fill=SOFT)
    d.box(520, 370, 400, 72, "RabbitMQ", l['mq_l'], l['mq_st'], fill=SOFT)
    d.line([(240, 320), (240, 370)]); d.t(248, 350, l['jdbc'], 12, 400, "start", QUIET)
    d.line([(720, 320), (720, 370)], both=True); d.t(728, 350, l['amqp'], 12, 400, "start", QUIET)
    return d.svg(l['c_title'])

def deployment(l):
    d = D(960, 520)
    d.box(20, 20, 920, 480, "", (), None, fill=PANEL)
    d.t(36, 44, "«device» " + l['host'], 13, 600)
    d.box(50, 62, 260, 40, "", ())
    d.t(180, 87, l['browser'], 14, 600, "middle")
    d.box(50, 150, 860, 330, "", (), None, fill="#ffffff")
    d.t(66, 172, "«execution environment» " + l['compose'], 13, 600)
    d.line([(180, 102), (180, 150)]); d.t(188, 131, l['http'], 12, 400, "start", QUIET)
    svc = [("learner", "nitrogen-learner:local", ":8081"), ("authoring", "nitrogen-authoring:local", ":8082"),
           ("delivery", "nitrogen-delivery:local", ":8083"), ("notification", "nitrogen-notification:local", ":8084")]
    xs = [80, 290, 500, 710]
    for x, (n, img, port) in zip(xs, svc):
        d.box(x, 190, 190, 74, n, [img, port], fill=SOFT)
    centers = [x + 95 for x in xs]
    for c in centers: d.line([(c, 264), (c, 294)], arrow=False)
    d.line([(centers[0], 294), (centers[-1], 294)], arrow=False)
    vi = l is L['vi']
    infra = [(80, 250, "PostgreSQL", ["postgres:16-alpine, :5432", "5 database, kể cả keycloak_db" if vi else "5 databases incl. keycloak_db"], "JDBC"),
             (370, 230, "RabbitMQ", ["rabbitmq:3.13-management", ":5672, :15672"], "AMQP"),
             (640, 250, "Keycloak", ["keycloak:26.5.6", ":8180 → 8080"], "JWKS")]
    for x, w, n, ln, lab in infra:
        cx = x + w/2
        d.box(x, 344, w, 74, n, ln, fill=SOFT)
        d.line([(cx, 294), (cx, 344)]); d.t(cx + 8, 324, lab, 12, 400, "start", QUIET)
    d.line([(765, 418), (765, 452), (205, 452), (205, 418)]); d.t(485, 445, "JDBC (keycloak_db)", 12, 400, "middle", QUIET)
    return d.svg(l['d_title'])

def datamodel(l):
    d = D(1000, 560)
    os_ = l['only_schema']
    dl = ["practice: practice_attempts,", "attempt_items, exercise_responses,", "grading_runs, attempt_topic_results", "integration: outbox_events,", "processed_messages"]
    ll = ["identity: users, user_roles, oauth_accounts,", "email_verification_tokens, refresh_tokens,", "password_reset_tokens", "administration: audit_logs, security_events", f"progress, flashcard: {os_}", "integration: outbox_events, processed_messages"]
    al = ["curriculum, chemistry, content,", f"assessment, examination, simulation: {os_}", "integration: outbox_events, processed_messages"]
    hd = D.hh(dl, 1) + 4; hl = D.hh(ll, 1) + 4
    d.box(340, 20, 320, hd, "delivery_db", dl, "database")
    y2 = 20 + hd + 90
    d.box(20, y2, 420, hl, "learner_db", ll, "database")
    d.box(560, y2, 420, hl, "authoring_db", al, "database")
    y3 = y2 + hl + 30
    d.box(20, y3, 420, None, "notification_db", [f"email: {os_}", "integration: outbox_events, processed_messages"], "database", fill=SOFT)
    d.box(560, y3, 420, D.hh([f"email: {os_}", "x"], 1) + 10, "keycloak_db", [l['kc_db']], "database", fill=SOFT)
    my = 20 + hd // 2
    d.line([(340, my), (230, my), (230, y2)], dashed=True)
    d.t(238, y2 - 30, l['ref1'][0], 12, 400, "start", QUIET); d.t(238, y2 - 14, l['ref1'][1], 12, 400, "start", QUIET)
    d.line([(660, my), (770, my), (770, y2)], dashed=True)
    d.t(762, y2 - 30, l['ref2'][0], 12, 400, "end", QUIET); d.t(762, y2 - 14, l['ref2'][1], 12, 400, "end", QUIET)
    d.h = y3 + D.hh([f"email: {os_}", "x"], 1) + 10 + 20
    return d.svg(l['m_title'])

def service(l):
    d = D(980, 540)
    d.box(20, 20, 560, 392, "", (), None, fill=PANEL)
    d.t(36, 44, "«Spring Boot» " + l['svc'], 13, 600)
    d.box(60, 64, 480, 72, "web", l['web_l'])
    d.box(60, 170, 480, 72, "service", l['service_l'])
    d.box(60, 276, 480, 56, "repository + domain", l['repo_l'])
    d.line([(300, 136), (300, 170)]); d.line([(300, 242), (300, 276)])
    d.box(160, 450, 280, 56, l['pg_svc'], l['pg_svc_l'], fill=SOFT)
    d.line([(300, 332), (300, 450)])
    d.box(640, 20, 320, 392, "", (), None, fill=PANEL)
    d.t(656, 44, "«library» " + l['lib'], 13, 600)
    for n, ln, y in [("security", l['sec_l'], 72), ("outbox / messaging", l['out_l'], 178), ("persistence", l['per_l'], 276), ("observability", l['obs_l'], 346)]:
        d.box(670, y, 260, 56, n, ln, fill="#ffffff")
    for y in (100, 206, 304):
        d.line([(540, y), (670, y)], dashed=True); d.t(605, y - 8, l['uses'], 12, 400, "middle", QUIET)
    return d.svg(l['s_title'])

def events(l):
    d = D(980, 420)
    d.box(20, 30, 250, 100, l['tx'], l['tx_l'], l['tx_st'])
    d.box(390, 30, 220, 100, "OutboxPublisher", l['pub_l'])
    d.box(730, 30, 230, 64, "nitrogen.events.v1", [], l['exch_st'], fill=SOFT)
    d.line([(270, 62), (390, 62)]); d.t(330, 54, l['read_outbox'], 12, 400, "middle", QUIET)
    d.line([(610, 62), (730, 62)]); d.t(670, 54, l['publish'], 12, 400, "middle", QUIET)
    d.box(730, 190, 230, 64, l['queue'], [], l['queue_st'], fill=SOFT)
    d.line([(845, 94), (845, 190)]); d.t(853, 146, l['route'], 12, 400, "start", QUIET)
    d.box(390, 190, 220, 84, "RabbitIdempotentConsumer", l['cons_l'], title_size=13)
    d.line([(730, 222), (610, 222)]); d.t(670, 214, l['deliver'], 12, 400, "middle", QUIET)
    d.box(20, 190, 250, 84, l['pm'], l['pm_l'])
    d.line([(390, 222), (270, 222)]); d.t(330, 214, l['write'], 12, 400, "middle", QUIET)
    d.box(730, 320, 230, 78, "Dead letter", l['dlq_l'], fill=SOFT)
    d.line([(845, 254), (845, 320)]); d.t(853, 291, l['reject'], 12, 400, "start", QUIET)
    return d.svg(l['e_title'])

DOCS = Path(__file__).resolve().parents[1] / "docs"
for lang, l in L.items():
    target = DOCS / lang / "developer" / "architecture" / "assets"
    target.mkdir(parents=True, exist_ok=True)
    for name, fn in [("system-components", components), ("deployment-local", deployment), ("data-model", datamodel), ("service-layers", service), ("event-flow", events)]:
        (target / f"{name}.svg").write_text(fn(l), encoding="utf-8")
print("Đã sinh sơ đồ vào", DOCS)
