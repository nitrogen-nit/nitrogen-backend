package vn.nitrogen.curriculum.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.nitrogen.curriculum.domain.CurriculumNode;

public interface CurriculumNodeRepository extends JpaRepository<CurriculumNode, UUID> {

    Optional<CurriculumNode> findByCode(String code);

    List<CurriculumNode> findByCurriculumIdOrderBySortOrder(UUID curriculumId);
}
