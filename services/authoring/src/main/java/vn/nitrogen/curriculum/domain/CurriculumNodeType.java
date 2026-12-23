package vn.nitrogen.curriculum.domain;

public enum CurriculumNodeType {
    GRADE,
    CHAPTER,
    LESSON,
    TOPIC;

    public boolean canContain(CurriculumNodeType child) {
        return switch (this) {
            case GRADE -> child == CHAPTER ;
            case CHAPTER -> child == LESSON;
            case LESSON -> child == TOPIC;
            case TOPIC -> false;
        };
    }
}
