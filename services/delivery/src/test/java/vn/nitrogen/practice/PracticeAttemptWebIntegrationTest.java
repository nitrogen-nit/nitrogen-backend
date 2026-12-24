package vn.nitrogen.practice;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import nitrogen.testing.support.TestcontainersBase;
import vn.nitrogen.platform.security.NitrogenAuthenticationToken;
import vn.nitrogen.platform.security.NitrogenPrincipal;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
class PracticeAttemptWebIntegrationTest extends TestcontainersBase {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void startsAndReadsPracticeAttempt() throws Exception {
        // Practice không có bảng user: user id là subject của token (ADR 0004).
        UUID learnerId = UUID.randomUUID();
        UUID originId = UUID.randomUUID();

        MvcResult result = mockMvc.perform(post("/api/v1/practice-attempts")
                        .with(user(learnerId, "STUDENT"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "attemptKind", "TOPIC_PRACTICE",
                                "originType", "CURRICULUM_NODE",
                                "originId", originId))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/v1/practice-attempts/")))
                .andExpect(jsonPath("$.userId").value(learnerId.toString()))
                .andExpect(jsonPath("$.attemptKind").value("TOPIC_PRACTICE"))
                .andExpect(jsonPath("$.originType").value("CURRICULUM_NODE"))
                .andExpect(jsonPath("$.originId").value(originId.toString()))
                .andExpect(jsonPath("$.attemptNo").value(1))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.gradingStatus").value("NOT_REQUIRED"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        String attemptId = body.get("id").asText();

        mockMvc.perform(get("/api/v1/practice-attempts/{attemptId}", attemptId)
                        .with(user(learnerId, "STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(attemptId))
                .andExpect(jsonPath("$.userId").value(learnerId.toString()))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(get("/api/v1/practice-attempts")
                        .with(user(learnerId, "STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(attemptId))
                .andExpect(jsonPath("$[0].userId").value(learnerId.toString()));
    }

    /** Xác thực không đến từ access token của Nitrogen thì không có quyền gọi API. */
    @Test
    void rejectsAuthenticationWithoutNitrogenAuthority() throws Exception {
        mockMvc.perform(get("/api/v1/practice-attempts")
                        .with(SecurityMockMvcRequestPostProcessors.user(UUID.randomUUID().toString())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    void rejectsSecondActiveAttemptForSameOrigin() throws Exception {
        UUID learnerId = UUID.randomUUID();
        UUID originId = UUID.randomUUID();
        String body = objectMapper.writeValueAsString(Map.of(
                "attemptKind", "TOPIC_PRACTICE",
                "originType", "CURRICULUM_NODE",
                "originId", originId));

        mockMvc.perform(post("/api/v1/practice-attempts")
                        .with(user(learnerId, "STUDENT"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/practice-attempts")
                        .with(user(learnerId, "STUDENT"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ATTEMPT_ACTIVE_EXISTS"));
    }

    @Test
    void anotherUserCannotReadAttempt() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID originId = UUID.randomUUID();

        String requestBody = objectMapper.writeValueAsString(
                Map.of(
                        "attemptKind", "TOPIC_PRACTICE",
                        "originType", "CURRICULUM_NODE",
                        "originId", originId
                ));

        MvcResult created = mockMvc.perform(
                        post("/api/v1/practice-attempts")
                                .with(user(ownerId, "STUDENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();

        String attemptId = objectMapper
                .readTree(created.getResponse().getContentAsString())
                .get("id")
                .asText();

        // Chủ sở hữu đọc được
        mockMvc.perform(
                        get("/api/v1/practice-attempts/{id}", attemptId)
                                .with(user(ownerId, "STUDENT")))
                .andExpect(status().isOk());

        // Người khác, ở mọi role, không được đọc và không thấy trong danh sách của mình
        for (String role : List.of("STUDENT", "TEACHER", "ADMIN")) {
            mockMvc.perform(
                            get("/api/v1/practice-attempts/{id}", attemptId)
                                    .with(user(otherUserId, role)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.errorCode").value("ATTEMPT_NOT_FOUND"));
        }
        mockMvc.perform(get("/api/v1/practice-attempts").with(user(otherUserId, "STUDENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        // Anonymous không được đọc
        mockMvc.perform(
                        get("/api/v1/practice-attempts/{id}", attemptId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidParametersAreClientErrors() throws Exception {
        for (String path : List.of("/api/v1/practice-attempts/not-a-uuid", "/api/v1/practice-attempts?limit=abc",
                "/api/v1/practice-attempts?limit=99")) {
            mockMvc.perform(get(path).with(user(UUID.randomUUID(), "STUDENT")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void unknownPathReturns404AndWrongMethodReturns405() throws Exception {
        UUID learnerId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/does-not-exist").with(user(learnerId, "STUDENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        mockMvc.perform(delete("/api/v1/practice-attempts").with(user(learnerId, "STUDENT")).with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.errorCode").value("METHOD_NOT_ALLOWED"));
    }

    private static RequestPostProcessor user(UUID userId, String role) {
        var principal = new NitrogenPrincipal(userId, "https://sso.example.test", "subject-" + userId, Set.of(role));
        return authentication(new NitrogenAuthenticationToken(
                principal, null, AuthorityUtils.createAuthorityList("PRINCIPAL_USER", "ROLE_" + role)));
    }
}
