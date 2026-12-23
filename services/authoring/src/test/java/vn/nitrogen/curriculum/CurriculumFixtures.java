package vn.nitrogen.curriculum;

import vn.nitrogen.curriculum.domain.Curriculum;
import vn.nitrogen.curriculum.domain.CurriculumNode;
import vn.nitrogen.curriculum.domain.CurriculumNodeType;
import vn.nitrogen.curriculum.repository.CurriculumNodeRepository;
import vn.nitrogen.curriculum.repository.CurriculumRepository;

/**
 * Dữ liệu mẫu dùng chung cho test của module curriculum.
 *
 * <p>{@code prefix} đứng đầu mọi mã vì mã là duy nhất toàn hệ thống: test nào commit
 * dữ liệu thật phải dùng prefix riêng để không đụng test khác.
 */
public final class CurriculumFixtures {

    private CurriculumFixtures() {
    }

    public static Curriculum curriculum(String prefix) {
        return new Curriculum(prefix + "-THPT", "Chương trình " + prefix);
    }

    public static CurriculumNode grade10(Curriculum curriculum, String prefix) {
        return CurriculumNode.root(curriculum.getId(), prefix + "10", "Lớp 10", 10, 1);
    }

    /** Lưu một cây hợp lệ đủ bốn cấp, trong đó lớp 10 có hai chương. */
    public static SampleTree saveSampleTree(
            CurriculumRepository curricula, CurriculumNodeRepository nodes, String prefix) {
        Curriculum curriculum = curricula.saveAndFlush(curriculum(prefix));
        CurriculumNode grade = nodes.saveAndFlush(grade10(curriculum, prefix));
        CurriculumNode chapter1 = nodes.saveAndFlush(CurriculumNode.child(
                grade, CurriculumNodeType.CHAPTER, prefix + "10-C1", "Chương 1", 1));
        CurriculumNode chapter2 = nodes.saveAndFlush(CurriculumNode.child(
                grade, CurriculumNodeType.CHAPTER, prefix + "10-C2", "Chương 2", 2));
        CurriculumNode lesson = nodes.saveAndFlush(CurriculumNode.child(
                chapter1, CurriculumNodeType.LESSON, prefix + "10-C1-B1", "Bài 1", 1));
        CurriculumNode topic = nodes.saveAndFlush(CurriculumNode.child(
                lesson, CurriculumNodeType.TOPIC, prefix + "10-C1-B1-T1", "Chủ đề 1", 1));
        return new SampleTree(curriculum, grade, chapter1, chapter2, lesson, topic);
    }

    public record SampleTree(
            Curriculum curriculum,
            CurriculumNode grade,
            CurriculumNode chapter1,
            CurriculumNode chapter2,
            CurriculumNode lesson,
            CurriculumNode topic) {
    }
}
