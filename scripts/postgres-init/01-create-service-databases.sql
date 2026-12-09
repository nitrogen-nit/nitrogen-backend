-- Local only: một PostgreSQL container chứa database riêng cho từng service (ADR 0004).
-- Chạy một lần khi volume postgres-data còn rỗng (docker-entrypoint-initdb.d).
-- Production dùng database (hoặc instance) riêng và user riêng cho mỗi service.

-- Tên database theo kế hoạch v3. notification_db và keycloak_db, cùng role
-- owner/app cho từng database, thêm ở NIT-156.
CREATE DATABASE core_db;
CREATE DATABASE content_db;
CREATE DATABASE runtime_db;
