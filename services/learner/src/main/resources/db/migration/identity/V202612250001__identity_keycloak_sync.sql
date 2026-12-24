-- Việc đưa trạng thái tài khoản sang Keycloak, một dòng cho mỗi user. Dòng này không chứa trạng
-- thái cần đặt: job luôn đọc users.status hiện tại, nên lần chạy lại cũ không ghi đè được thay đổi mới.
CREATE TABLE identity.keycloak_sync (
    user_id UUID PRIMARY KEY REFERENCES identity.users(id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL,
    -- Tăng mỗi lần có yêu cầu mới; job chỉ báo xong khi revision chưa đổi từ lúc nhận việc.
    revision BIGINT NOT NULL DEFAULT 1,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    -- Một replica đang gọi Keycloak cho user này; hết hạn thì replica khác được nhận lại.
    leased_until TIMESTAMPTZ,
    requested_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_keycloak_sync_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT chk_keycloak_sync_attempts CHECK (attempts >= 0)
);

CREATE INDEX ix_keycloak_sync_pending ON identity.keycloak_sync (next_attempt_at) WHERE status = 'PENDING';

-- Một dòng duy nhất: thao tác quản trị tài khoản chạy lần lượt, để không mất ADMIN cuối cùng.
CREATE TABLE identity.admin_lease (
    singleton BOOLEAN PRIMARY KEY DEFAULT true,
    holder UUID,
    leased_until TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_admin_lease_singleton CHECK (singleton)
);

INSERT INTO identity.admin_lease (leased_until) VALUES ('-infinity');
