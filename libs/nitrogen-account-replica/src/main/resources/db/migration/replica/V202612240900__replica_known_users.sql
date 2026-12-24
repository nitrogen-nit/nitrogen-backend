-- Module replica — bản sao dữ liệu thuộc service khác. Không sửa tay: nguồn chuẩn là learner.
CREATE SCHEMA IF NOT EXISTS replica;

CREATE TABLE replica.known_users (
    issuer VARCHAR(512) NOT NULL,
    subject VARCHAR(255) NOT NULL,
    user_id UUID NOT NULL,
    -- Không CHECK theo danh sách: learner thêm status mới thì bản sao vẫn nhận, và mọi giá trị
    -- khác ACTIVE đều bị từ chối.
    status VARCHAR(24) NOT NULL,
    -- identity.users.row_version tại learner.
    source_version BIGINT NOT NULL,
    -- Thời điểm gần nhất biết chắc trạng thái này đúng tại learner. Quá hạn thì phải hỏi lại.
    verified_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_known_users PRIMARY KEY (issuer, subject),
    CONSTRAINT chk_known_users_status_not_blank CHECK (length(trim(status)) > 0),
    CONSTRAINT chk_known_users_source_version CHECK (source_version >= 0)
);
