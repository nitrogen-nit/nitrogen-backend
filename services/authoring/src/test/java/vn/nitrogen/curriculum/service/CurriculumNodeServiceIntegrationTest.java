package vn.nitrogen.curriculum.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import nitrogen.testing.support.TestcontainersBase;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.curriculum.CurriculumFixtures;
import vn.nitrogen.curriculum.domain.Curriculum;
import vn.nitrogen.curriculum.domain.CurriculumNode;
import vn.nitrogen.curriculum.domain.CurriculumNodeType;
import vn.nitrogen.curriculum.repository.CurriculumNodeRepository;
import vn.nitrogen.curriculum.repository.CurriculumRepository;

/** Mỗi test chạy trong một transaction và được rollback, nên không để lại dữ liệu cho test khác. */
@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
@Transactional
class CurriculumNodeServiceIntegrationTest extends TestcontainersBase {

    @Autowired
    private CurriculumRepository curricula;

    @Autowired
    private CurriculumNodeRepository nodes;

    @Autowired
    private CurriculumNodeService service;

    @Test
    void movesLessonToAnotherChapter() {
        CurriculumNode lop10 = saveGrade10();
        CurriculumNode chuong1 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1);
        CurriculumNode chuong2 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C2", "Chương 2", 2);
        CurriculumNode bai1 = service.addChild(
                chuong1.getId(), CurriculumNodeType.LESSON, "HOA10-C1-B1", "Bài 1", 1);

        CurriculumNode ketQua = service.move(bai1.getId(), chuong2.getId(), 5);

        assertThat(ketQua.getParentId()).isEqualTo(chuong2.getId());
        assertThat(ketQua.getSortOrder()).isEqualTo(5);
    }

    @Test
    void rejectsMovingToAnotherGrade() {
        CurriculumNode lop10 = saveGrade10();
        CurriculumNode lop11 = nodes.saveAndFlush(
                CurriculumNode.root(lop10.getCurriculumId(), "HOA11", "Lớp 11", 11, 2));
        CurriculumNode chuong1 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1);

        assertThatThrownBy(() -> service.move(chuong1.getId(), lop11.getId(), 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Node and new parent must belong to the same grade.");
    }

    @Test
    void rejectsMovingToAnotherCurriculum() {
        CurriculumNode lop10 = saveGrade10();
        CurriculumNode chuong1 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1);
        Curriculum toan = curricula.saveAndFlush(new Curriculum("TOAN-THPT", "Toán THPT"));
        CurriculumNode toan10 = nodes.saveAndFlush(
                CurriculumNode.root(toan.getId(), "TOAN10", "Lớp 10", 10, 1));

        assertThatThrownBy(() -> service.move(chuong1.getId(), toan10.getId(), 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Node and new parent must belong to the same curriculum.");
    }

    @Test
    void rejectsMovingChapterUnderLesson() {
        CurriculumNode lop10 = saveGrade10();
        CurriculumNode chuong1 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1);
        CurriculumNode bai1 = service.addChild(
                chuong1.getId(), CurriculumNodeType.LESSON, "HOA10-C1-B1", "Bài 1", 1);

        assertThatThrownBy(() -> service.move(chuong1.getId(), bai1.getId(), 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("CHAPTER cannot be placed under LESSON.");
    }

    @Test
    void addsChapterUnderGrade() {
        CurriculumNode lop10 = saveGrade10();

        CurriculumNode chuong1 = service.addChild(
                lop10.getId(), CurriculumNodeType.CHAPTER, "HOA10-C1", "Cấu tạo nguyên tử", 1);

        System.out.println(">>> Đã lưu: " + chuong1.getTitle()
                + " | mã " + chuong1.getCode()
                + " | lớp " + chuong1.getGrade()
                + " | nằm dưới: " + lop10.getTitle());

        assertThat(nodes.findByCode("HOA10-C1")).isPresent();
        assertThat(chuong1.getParentId()).isEqualTo(lop10.getId());
        assertThat(chuong1.getGrade()).isEqualTo(10);
    }

    @Test
    void rejectsLessonDirectlyUnderGrade() {
        CurriculumNode lop10 = saveGrade10();

        assertThatThrownBy(() -> service.addChild(
                lop10.getId(), CurriculumNodeType.LESSON, "HOA10-B1", "Bài đặt sai chỗ", 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("LESSON cannot be placed under GRADE.")
                .satisfies(loi -> System.out.println(">>> Bị chặn: " + loi.getMessage()));
    }

    @Test
    void rejectsUnknownNodes() {
        CurriculumNode lop10 = saveGrade10();
        UUID khongTonTai = UUID.randomUUID();

        assertThatThrownBy(() -> service.addChild(
                khongTonTai, CurriculumNodeType.CHAPTER, "HOA10-C1", "Chương 1", 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Parent node does not exist.");
        assertThatThrownBy(() -> service.move(khongTonTai, lop10.getId(), 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Node does not exist.");
        assertThatThrownBy(() -> service.move(lop10.getId(), khongTonTai, 1))
                .isInstanceOf(BusinessException.class)
                .hasMessage("New parent node does not exist.");
    }

    private CurriculumNode saveGrade10() {
        Curriculum hoa = curricula.saveAndFlush(CurriculumFixtures.curriculum("HOA"));
        return nodes.saveAndFlush(CurriculumFixtures.grade10(hoa, "HOA"));
    }
}
