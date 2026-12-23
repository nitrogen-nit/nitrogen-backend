package vn.nitrogen.curriculum.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import nitrogen.testing.support.TestcontainersBase;
import vn.nitrogen.curriculum.CurriculumFixtures;
import vn.nitrogen.curriculum.CurriculumFixtures.SampleTree;
import vn.nitrogen.curriculum.domain.Curriculum;
import vn.nitrogen.curriculum.domain.CurriculumNode;
import vn.nitrogen.curriculum.domain.CurriculumNodeType;
import vn.nitrogen.curriculum.domain.CurriculumStatus;

@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
@Transactional
class CurriculumRepositoryTest extends TestcontainersBase {

    @Autowired
    private CurriculumRepository curricula;

    @Autowired
    private CurriculumNodeRepository nodes;

    @Autowired
    private JdbcTemplate jdbc;

    // trùng mã chương trình
    @Test
    void rejectsDuplicateCurriculumCode() {
        saveHoa();

        assertThatThrownBy(() -> curricula.saveAndFlush(new Curriculum("HOA-THPT", "Tên khác")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_curricula_code");
    }

    // Trùng mã node
    @Test
    void rejectsDuplicateNodeCode() {
        Curriculum hoa = saveHoa();
        nodes.saveAndFlush(CurriculumNode.root(hoa.getId(), "HOA10", "Lớp 10", 10, 1));

        assertRejected(CurriculumNode.root(hoa.getId(), "HOA10", "Lớp 11", 11, 2),
                "uk_curriculum_nodes_code");
    }

    // Lớp 13 không tồn tại
    @Test
    void rejectsInvalidGrade() {
        Curriculum hoa = saveHoa();

        assertRejected(CurriculumNode.root(hoa.getId(), "HOA13", "Lớp 13", 13, 1), "chk_curriculum_nodes_grade");
    }

    // Hai lớp cùng đứng vị trí số 1
    @Test
    void rejectsDuplicateSortOrder() {
        Curriculum hoa = saveHoa();
        nodes.saveAndFlush(CurriculumNode.root(hoa.getId(), "HOA10", "Lớp 10", 10, 1));

        assertRejected(CurriculumNode.root(hoa.getId(), "HOA11", "Lớp 11", 11, 1), "uk_curriculum_nodes_order");
    }

    // Cha chưa từng được lưu vào database
    @Test
    void rejectsMissingParent() {
        Curriculum hoa = saveHoa();
        CurriculumNode chaChuaLuu = CurriculumNode.root(hoa.getId(), "HOA10", "Lớp 10", 10, 1);

        assertRejected(
                CurriculumNode.child(chaChuaLuu, CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1),
                "fk_curriculum_nodes_parent");
    }

    // Cha có thật nhưng thuộc chương trình khác. Java không tạo được dữ liệu này nên dùng SQL.
    @Test
    void rejectsParentFromAnotherCurriculum() {
        SampleTree hoa = CurriculumFixtures.saveSampleTree(curricula, nodes, "HOA");
        SampleTree toan = CurriculumFixtures.saveSampleTree(curricula, nodes, "TOAN");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE curriculum.curriculum_nodes SET parent_id = ? WHERE id = ?",
                toan.chapter1().getId(), hoa.lesson().getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_curriculum_nodes_parent");
    }

    @Test
    void findsNodesOfOneCurriculumOnly() {
        SampleTree hoa = CurriculumFixtures.saveSampleTree(curricula, nodes, "HOA");
        CurriculumFixtures.saveSampleTree(curricula, nodes, "TOAN");

        assertThat(nodes.findByCurriculumIdOrderBySortOrder(hoa.curriculum().getId()))
                .containsExactlyInAnyOrder(
                        hoa.grade(), hoa.chapter1(), hoa.chapter2(), hoa.lesson(), hoa.topic())
                .extracting(CurriculumNode::getSortOrder)
                .isSorted();
    }

    @Test
    void publishesDraftCurriculum() {
        Curriculum hoa = saveHoa();
        assertThat(hoa.getStatus()).isEqualTo(CurriculumStatus.DRAFT);

        hoa.publish();
        curricula.saveAndFlush(hoa);

        assertThat(jdbc.queryForObject(
                "SELECT status FROM curriculum.curricula WHERE id = ?", String.class, hoa.getId()))
                .isEqualTo("PUBLISHED");
    }

    private Curriculum saveHoa() {
        return curricula.saveAndFlush(CurriculumFixtures.curriculum("HOA"));
    }

    private void assertRejected(CurriculumNode node, String constraint) {
        assertThatThrownBy(() -> nodes.saveAndFlush(node))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }
}
