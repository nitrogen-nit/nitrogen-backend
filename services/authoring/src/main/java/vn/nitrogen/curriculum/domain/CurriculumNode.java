package vn.nitrogen.curriculum.domain;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import vn.nitrogen.common.domain.AbstractIdentifiableEntity;


@Entity
@Table(schema = "curriculum", name = "curriculum_nodes")
public class CurriculumNode extends AbstractIdentifiableEntity {
    @Column(name = "curriculum_id", nullable = false, updatable = false)
    private UUID curriculumId;

    @Column(name = "parent_id")
    private UUID parentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "node_type", nullable = false, length = 24)
    private CurriculumNodeType nodeType;

    @Column(name = "code", nullable = false, length = 80)
    private String code;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "grade", nullable = false)
    private int grade;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;


    protected CurriculumNode() {
        // JPA need null functional constructor
    }

    private CurriculumNode(
            UUID curriculumId,
            UUID parentId,
            CurriculumNodeType nodeType,
            String code,
            String title,
            int grade,
            int sortOrder) {
        this.curriculumId = curriculumId;
        this.parentId = parentId;
        this.nodeType = nodeType;
        this.code = code;
        this.title = title;
        this.grade = grade;
        this.sortOrder = sortOrder;
    }

    public static CurriculumNode root(UUID curriculumId, String code, String title, int grade, int sortOrder) {
        return new CurriculumNode(curriculumId, null, CurriculumNodeType.GRADE, code, title, grade, sortOrder);
    }

    public static CurriculumNode child(CurriculumNode parent, CurriculumNodeType nodeType, String code, String title, int sortOrder) {
        return new CurriculumNode(parent.getCurriculumId(), parent.getId(), nodeType, code, title, parent.getGrade(), sortOrder);
    }


    public void moveTo(CurriculumNode newParent, int newSortOrder) {
        this.parentId = newParent.getId();
        this.sortOrder = newSortOrder;
    }

    public UUID getCurriculumId() {
        return curriculumId;
    }

    public UUID getParentId() {
        return parentId;
    }

    public CurriculumNodeType getNodeType() {
        return nodeType;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public int getGrade() {
        return grade;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

}
