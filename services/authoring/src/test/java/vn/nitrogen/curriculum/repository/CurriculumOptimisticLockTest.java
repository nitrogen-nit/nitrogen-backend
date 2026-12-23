package vn.nitrogen.curriculum.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.nitrogen.curriculum.CurriculumFixtures;
import vn.nitrogen.curriculum.CurriculumFixtures.SampleTree;
import vn.nitrogen.curriculum.domain.Curriculum;
import vn.nitrogen.curriculum.domain.CurriculumNode;

/**
 * Hai người cùng sửa một dòng: người lưu sau bị báo lỗi, không ghi đè người lưu trước.
 *
 * <p>Lớp này cố ý KHÔNG có {@code @Transactional}: hai lần sửa phải nằm ở hai
 * transaction thật. Dữ liệu được commit nên phải tự dọn sau mỗi test.
 */
@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
class CurriculumOptimisticLockTest extends TestcontainersBase {

    @Autowired
    private CurriculumRepository curricula;

    @Autowired
    private CurriculumNodeRepository nodes;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private SampleTree tree;

    @BeforeEach
    void saveTree() {
        tree = CurriculumFixtures.saveSampleTree(curricula, nodes, "LOCK");
    }

    @AfterEach
    void deleteTree() {
        // Xoá từ lá lên gốc vì khoá ngoại không cho xoá cha khi còn con.
        nodes.deleteById(tree.topic().getId());
        nodes.deleteById(tree.lesson().getId());
        nodes.deleteById(tree.chapter1().getId());
        nodes.deleteById(tree.chapter2().getId());
        nodes.deleteById(tree.grade().getId());
        curricula.deleteById(tree.curriculum().getId());
    }

    @Test
    void rejectsSavingAnOutdatedCurriculum() {
        Curriculum openedByA = curricula.findById(tree.curriculum().getId()).orElseThrow();
        Curriculum openedByB = curricula.findById(tree.curriculum().getId()).orElseThrow();

        openedByA.rename("Tên của A");
        curricula.saveAndFlush(openedByA);

        openedByB.rename("Tên của B");
        assertThatThrownBy(() -> curricula.saveAndFlush(openedByB))
                .isInstanceOf(OptimisticLockingFailureException.class);

        Curriculum saved = curricula.findById(tree.curriculum().getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Tên của A");
        assertThat(saved.getRowVersion()).isEqualTo(1);
    }

    @Test
    void rejectsConcurrentMoveOfTheSameNode() {
        TransactionTemplate userA = newTransaction();
        TransactionTemplate userB = newTransaction();

        // B mở transaction và đọc bài học trước; A chen vào sửa và commit; B lưu sau cùng.
        assertThatThrownBy(() -> userB.executeWithoutResult(b -> {
            CurriculumNode readByB = nodes.findById(tree.lesson().getId()).orElseThrow();

            userA.executeWithoutResult(a -> {
                CurriculumNode readByA = nodes.findById(tree.lesson().getId()).orElseThrow();
                readByA.moveTo(tree.chapter2(), 1);
            });

            readByB.moveTo(tree.chapter1(), 9);
            nodes.saveAndFlush(readByB);
        })).isInstanceOf(OptimisticLockingFailureException.class);

        CurriculumNode saved = nodes.findById(tree.lesson().getId()).orElseThrow();
        assertThat(saved.getParentId()).isEqualTo(tree.chapter2().getId());
        assertThat(saved.getSortOrder()).isEqualTo(1);
    }

    private TransactionTemplate newTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }
}
