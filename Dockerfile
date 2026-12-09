# syntax=docker/dockerfile:1
#
# Một Dockerfile cho cả bốn service; chọn service bằng build arg:
#   docker build --build-arg SERVICE=identity-service -t nitrogen-identity-service .
# SERVICE là tên thư mục dưới services/.

ARG SERVICE=identity-service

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

FROM eclipse-temurin:21-jre-alpine
ARG SERVICE
WORKDIR /app

# Nâng toàn bộ package của image gốc lên bản vá mới nhất trong cùng nhánh Alpine,
# để Trivy không chặn vì CVE đã có bản sửa (busybox, sqlite-libs, openssl...).
RUN apk upgrade --no-cache \
    && addgroup -S nitrogen \
    && adduser -S -G nitrogen nitrogen

COPY --from=build /workspace/services/${SERVICE}/target/${SERVICE}-*.jar /app/app.jar

ENV JAVA_OPTS="" \
    SPRING_PROFILES_ACTIVE=web

USER nitrogen:nitrogen
# Cổng thật do NITROGEN_WEB_PORT quyết định; mặc định mỗi service khác nhau
# (8081 identity, 8082 authoring, 8083 practice, 8084 learning).
EXPOSE 8081 8082 8083 8084

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
