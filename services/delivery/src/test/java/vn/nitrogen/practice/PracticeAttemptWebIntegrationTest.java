package vn.nitrogen.practice;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import nitrogen.testing.support.TestcontainersBase;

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
                        .with(user(learnerId.toString()))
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
                        .with(user(learnerId.toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(attemptId))
                .andExpect(jsonPath("$.userId").value(learnerId.toString()))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(get("/api/v1/practice-attempts")
                        .with(user(learnerId.toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(attemptId))
                .andExpect(jsonPath("$[0].userId").value(learnerId.toString()));
    }

    @Test
    void rejectsPrincipalWhoseNameIsNotAUserId() throws Exception {
        mockMvc.perform(post("/api/v1/practice-attempts")
                        .with(user("learner"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "attemptKind", "TOPIC_PRACTICE",
                                "originType", "CURRICULUM_NODE",
                                "originId", UUID.randomUUID()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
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
                        .with(user(learnerId.toString()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/practice-attempts")
                        .with(user(learnerId.toString()))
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
                                .with(user(ownerId.toString()))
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
                                .with(user(ownerId.toString())))
                .andExpect(status().isOk());

        // Người khác không được đọc
        mockMvc.perform(
                        get("/api/v1/practice-attempts/{id}", attemptId)
                                .with(user(otherUserId.toString())))
                .andExpect(status().isNotFound());

        // Anonymous không được đọc
        mockMvc.perform(
                        get("/api/v1/practice-attempts/{id}", attemptId))
                .andExpect(status().isUnauthorized());
    }

}
