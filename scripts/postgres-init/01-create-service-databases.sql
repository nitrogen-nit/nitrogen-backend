-- Local only: một PostgreSQL container chứa database riêng cho từng service (ADR 0004).
-- Chạy một lần khi volume postgres-data còn rỗng (docker-entrypoint-initdb.d).
-- Production dùng database (hoặc instance) riêng và user riêng cho mỗi service.

-- Tên database: <service>_db (ADR 0004). keycloak_db và role owner/app cho từng
-- database thêm ở NIT-156.
CREATE DATABASE learner_db;
CREATE DATABASE authoring_db;
CREATE DATABASE delivery_db;
CREATE DATABASE notification_db;
