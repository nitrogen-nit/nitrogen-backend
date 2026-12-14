# syntax=docker/dockerfile:1
#
# Một Dockerfile cho mọi service; chọn service bằng build arg:
#   docker build --build-arg SERVICE=learner -t nitrogen-learner .
# SERVICE là tên thư mục dưới services/.
#
# Hai cách tạo image, cùng một runtime:
#   - mặc định (stage from-source): build JAR bên trong Docker, dùng cho chạy local;
#   - --target prebuilt: chép JAR đã build sẵn ở dist/<service>/app.jar. CI dùng
#     cách này để image chứa đúng JAR đã build và quét, không tải lại Maven và
#     dependency trong Docker.

ARG SERVICE=learner

FROM eclipse-temurin:21-jdk-alpine AS build
ARG SERVICE
WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY contracts contracts
COPY libs libs
COPY services services

# -am: build kèm các thư viện mà service phụ thuộc, không build service khác.
RUN ./mvnw -B --no-transfer-progress -pl "services/${SERVICE}" -am package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# Nâng toàn bộ package của image gốc lên bản vá mới nhất trong cùng nhánh Alpine,
# để Trivy không chặn vì CVE đã có bản sửa (busybox, sqlite-libs, openssl...).
RUN apk upgrade --no-cache \
    && addgroup -S nitrogen \
    && adduser -S -G nitrogen nitrogen

ENV JAVA_OPTS="" \
    SPRING_PROFILES_ACTIVE=web

USER nitrogen:nitrogen
# Cổng thật do NITROGEN_WEB_PORT quyết định; mặc định mỗi service khác nhau
# (8081 learner, 8082 authoring, 8083 delivery, 8084 notification).
EXPOSE 8081 8082 8083 8084

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

FROM runtime AS prebuilt
ARG SERVICE
COPY dist/${SERVICE}/app.jar /app/app.jar

# Stage cuối là mặc định khi không truyền --target.
FROM runtime AS from-source
ARG SERVICE
COPY --from=build /workspace/services/${SERVICE}/target/${SERVICE}-*.jar /app/app.jar
