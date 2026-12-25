# syntax=docker/dockerfile:1
#
# Keycloak kèm theme, danh sách mật khẩu cấm và realm nitrogen, dùng cho môi trường server.
# Local vẫn chạy image gốc và mount các thư mục này, xem compose.local.yml.
#
#   docker build -t nitrogen-keycloak infra/keycloak

ARG KEYCLOAK_VERSION=26.5.6

FROM quay.io/keycloak/keycloak:${KEYCLOAK_VERSION} AS build

# Hai tuỳ chọn này được chốt lúc build, đổi lúc chạy sẽ không có tác dụng với --optimized.
ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true

COPY providers/ /opt/keycloak/providers/
COPY themes/ /opt/keycloak/themes/
# Build sẵn để container khởi động nhanh và tốn ít RAM hơn.
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:${KEYCLOAK_VERSION}
COPY --from=build /opt/keycloak/ /opt/keycloak/
COPY password-blacklists/ /opt/keycloak/data/password-blacklists/
# Chỉ được nạp khi realm chưa tồn tại. Realm đang chạy thì cập nhật bằng scripts/keycloak-apply.py.
COPY realms/ /opt/keycloak/data/import/

ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
CMD ["start", "--optimized", "--import-realm"]
