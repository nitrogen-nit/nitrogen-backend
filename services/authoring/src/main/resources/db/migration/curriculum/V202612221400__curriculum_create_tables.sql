CREATE TABLE curriculum.curricula (
    id UUID PRIMARY KEY,
    code VARCHAR(80) NOT NULL,
    name VARCHAR(255) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_curricula_code UNIQUE (code),
    CONSTRAINT chk_curricula_code CHECK (code ~ '^[A-Z0-9]+(-[A-Z0-9]+)*$'),
    CONSTRAINT chk_curricula_status CHECK (status IN ('DRAFT', 'PUBLISHED')),
    CONSTRAINT chk_curricula_version CHECK (row_version >= 0)
);

CREATE TABLE curriculum.curriculum_nodes (
    id UUID PRIMARY KEY,
    curriculum_id UUID NOT NULL,
    parent_id UUID,
    code VARCHAR(80) NOT NULL,
    node_type VARCHAR(24) NOT NULL,
    title VARCHAR(255) NOT NULL,
    grade INTEGER NOT NULL,
    sort_order INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_curriculum_nodes_code UNIQUE (code),
    CONSTRAINT uk_curriculum_nodes_tree UNIQUE (curriculum_id, id),
    CONSTRAINT uk_curriculum_nodes_order
        UNIQUE NULLS NOT DISTINCT (curriculum_id, parent_id, sort_order)
        DEFERRABLE INITIALLY IMMEDIATE,
    CONSTRAINT fk_curriculum_nodes_curriculum FOREIGN KEY (curriculum_id)
        REFERENCES curriculum.curricula (id) ON DELETE RESTRICT,
    CONSTRAINT fk_curriculum_nodes_parent FOREIGN KEY (curriculum_id, parent_id)
        REFERENCES curriculum.curriculum_nodes (curriculum_id, id) ON DELETE RESTRICT,
    CONSTRAINT chk_curriculum_nodes_code CHECK (code ~ '^[A-Z0-9]+(-[A-Z0-9]+)*$'),
    CONSTRAINT chk_curriculum_nodes_type
        CHECK (node_type IN ('GRADE', 'CHAPTER', 'LESSON', 'TOPIC')),
    CONSTRAINT chk_curriculum_nodes_root
        CHECK ((node_type = 'GRADE') = (parent_id IS NULL)),
    CONSTRAINT chk_curriculum_nodes_not_self CHECK (parent_id <> id),
    CONSTRAINT chk_curriculum_nodes_grade CHECK (grade BETWEEN 1 AND 12),
    CONSTRAINT chk_curriculum_nodes_order CHECK (sort_order > 0),
    CONSTRAINT chk_curriculum_nodes_version CHECK (row_version >= 0)
);