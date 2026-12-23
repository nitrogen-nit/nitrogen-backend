package vn.nitrogen.curriculum.service;

import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.curriculum.domain.CurriculumNode;
import vn.nitrogen.curriculum.domain.CurriculumNodeType;
import vn.nitrogen.curriculum.repository.CurriculumNodeRepository;


@Service
@Profile("core")
@Transactional(readOnly = true)
public class CurriculumNodeService {
    private final CurriculumNodeRepository nodes;

    public CurriculumNodeService(CurriculumNodeRepository nodes) {
        this.nodes = nodes;
    }

    @Transactional
    public CurriculumNode addChild(UUID parentId,  CurriculumNodeType nodeType, String code, String title, int sortOrder) {
        CurriculumNode parent = nodes.findById(parentId)
                .orElseThrow(() -> invalid("Parent node does not exist."));


        if(!parent.getNodeType().canContain(nodeType)) {
            throw invalid(nodeType + " cannot be placed under " + parent.getNodeType() + ".");
        }

        return nodes.saveAndFlush(CurriculumNode.child(parent, nodeType, code, title, sortOrder));
    }
    @Transactional
    public CurriculumNode move(UUID nodeId, UUID newParentId, int newSortOrder) {
        CurriculumNode node = nodes.findById(nodeId)
                .orElseThrow(() -> invalid("Node does not exist."));

        CurriculumNode newParent = nodes.findById(newParentId)
                .orElseThrow(() -> invalid("New parent node does not exist."));

        if(!newParent.getNodeType().canContain(node.getNodeType())) {
            throw invalid(node.getNodeType() + " cannot be placed under " + newParent.getNodeType() + ".");
        }


        if(!node.getCurriculumId().equals(newParent.getCurriculumId())) {
            throw invalid("Node and new parent must belong to the same curriculum.");

        }

        if(node.getGrade() != newParent.getGrade()) {
            throw invalid("Node and new parent must belong to the same grade.");
        }
        node.moveTo(newParent, newSortOrder);
        return nodes.saveAndFlush(node);

    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.status(), message);
    }
}
