-- Local only: một PostgreSQL container chứa database riêng cho từng service (ADR 0004).
-- Chạy một lần khi volume postgres-data còn rỗng (docker-entrypoint-initdb.d).
-- Production dùng database (hoặc instance) riêng và user riêng cho mỗi service.

CREATE DATABASE nitrogen_identity;
CREATE DATABASE nitrogen_authoring;
CREATE DATABASE nitrogen_practice;
CREATE DATABASE nitrogen_learning;
