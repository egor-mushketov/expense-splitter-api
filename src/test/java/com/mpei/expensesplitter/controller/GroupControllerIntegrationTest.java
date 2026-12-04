package com.mpei.expensesplitter.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mpei.expensesplitter.repository.GroupRepository;
import com.mpei.expensesplitter.service.GroupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.demo-data.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GroupControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private GroupService groupService;

    @BeforeEach
    void cleanDatabase() {
        groupRepository.findAll().forEach(group -> groupService.deleteGroup(group.getId()));
    }

    @Test
    void healthEndpointReturnsUpAndDemoDataIsDisabled() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void fullEndToEndExpenseSplittingAndSettlementFlow() throws Exception {
        // 1. Create group
        String createGroupPayload = """
                {
                  "name": "Отпуск",
                  "currency": "RUB",
                  "participants": ["Анна", "Иван"]
                }
                """;
        MvcResult createGroupResult = mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createGroupPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Отпуск"))
                .andExpect(jsonPath("$.currency").value("RUB"))
                .andExpect(jsonPath("$.participants", hasSize(2)))
                .andReturn();

        JsonNode groupJson = objectMapper.readTree(createGroupResult.getResponse().getContentAsString());
        long groupId = groupJson.get("id").asLong();
        long annaId = groupJson.get("participants").get(0).get("id").asLong();
        long ivanId = groupJson.get("participants").get(1).get("id").asLong();

        // 2. Add 3rd participant
        MvcResult addParticipantResult = mockMvc.perform(post("/api/groups/{id}/participants", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Дмитрий"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Дмитрий"))
                .andReturn();
        long dmitryId = objectMapper.readTree(addParticipantResult.getResponse().getContentAsString())
                .get("id").asLong();

        // 3. Add two expenses, then delete one
        MvcResult expense1Result = mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Отель",
                                  "amount": 3000.00,
                                  "payerId": %d,
                                  "participantIds": [%d, %d, %d]
                                }
                                """.formatted(annaId, annaId, ivanId, dmitryId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Отель"))
                .andExpect(jsonPath("$.amount").value(3000.0))
                .andExpect(jsonPath("$.splitAmong", hasSize(3)))
                .andReturn();

        MvcResult expense2Result = mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Ошибочная трата",
                                  "amount": 900.00,
                                  "payerId": %d,
                                  "participantIds": [%d, %d]
                                }
                                """.formatted(ivanId, ivanId, dmitryId)))
                .andExpect(status().isCreated())
                .andReturn();

        long expense2Id = objectMapper.readTree(expense2Result.getResponse().getContentAsString())
                .get("id").asLong();
        long expense1Id = objectMapper.readTree(expense1Result.getResponse().getContentAsString())
                .get("id").asLong();
        assertThat(expense1Id).isNotEqualTo(expense2Id);

        mockMvc.perform(delete("/api/groups/{id}/expenses/{expenseId}", groupId, expense2Id))
                .andExpect(status().isNoContent());

        // 4. Verify group list summary & group detail
        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].participantsCount").value(3))
                .andExpect(jsonPath("$[0].totalSpent").value(3000.0));

        mockMvc.perform(get("/api/groups/{id}", groupId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants", hasSize(3)))
                .andExpect(jsonPath("$.expenses", hasSize(1)));

        // 5. Check calculated balances & transfers (Анна +2000, Иван -1000, Дмитрий -1000)
        mockMvc.perform(get("/api/groups/{id}/balances", groupId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(groupId))
                .andExpect(jsonPath("$.currency").value("RUB"))
                .andExpect(jsonPath("$.totalSpent").value(3000.0))
                .andExpect(jsonPath("$.balances[0].balance").value(2000.0))
                .andExpect(jsonPath("$.balances[1].balance").value(-1000.0))
                .andExpect(jsonPath("$.balances[2].balance").value(-1000.0))
                .andExpect(jsonPath("$.transfers", hasSize(2)));

        // 6. Settle both debts and verify zero balances
        mockMvc.perform(post("/api/groups/{id}/settlements", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromParticipantId": %d,
                                  "toParticipantId": %d,
                                  "amount": 1000.00
                                }
                                """.formatted(ivanId, annaId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(1000.0));

        mockMvc.perform(post("/api/groups/{id}/settlements", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromParticipantId": %d,
                                  "toParticipantId": %d,
                                  "amount": 1000.00
                                }
                                """.formatted(dmitryId, annaId)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/groups/{id}/balances", groupId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balances[0].balance").value(0.0))
                .andExpect(jsonPath("$.balances[1].balance").value(0.0))
                .andExpect(jsonPath("$.balances[2].balance").value(0.0))
                .andExpect(jsonPath("$.transfers", hasSize(0)));

        // 7. Delete group with participants, expenses and settlements
        mockMvc.perform(delete("/api/groups/{id}", groupId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/groups/{id}", groupId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void negativeCasesReturnExpected404And400Errors() throws Exception {
        // 404 for unknown group
        mockMvc.perform(get("/api/groups/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", containsString("99999")))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        // 400 on duplicate participant name ignoring case and spaces during group creation
        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Ужин",
                                  "participants": ["Анна", " анна "]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        // Create valid group for remaining negative checks
        MvcResult created = mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Кино",
                                  "participants": ["Анна", "Иван"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode groupJson = objectMapper.readTree(created.getResponse().getContentAsString());
        long groupId = groupJson.get("id").asLong();
        long annaId = groupJson.get("participants").get(0).get("id").asLong();
        long ivanId = groupJson.get("participants").get(1).get("id").asLong();

        // 400 on duplicate participant addition
        mockMvc.perform(post("/api/groups/{id}/participants", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": " АННА "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 on expense amount <= 0
        mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Билеты",
                                  "amount": 0,
                                  "payerId": %d,
                                  "participantIds": [%d, %d]
                                }
                                """.formatted(annaId, annaId, ivanId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Билеты",
                                  "amount": -50.00,
                                  "payerId": %d,
                                  "participantIds": [%d, %d]
                                }
                                """.formatted(annaId, annaId, ivanId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 on invalid participant id in expense
        mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Билеты",
                                  "amount": 500.00,
                                  "payerId": 99999,
                                  "participantIds": [%d]
                                }
                                """.formatted(annaId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 on self-settlement
        mockMvc.perform(post("/api/groups/{id}/settlements", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromParticipantId": %d,
                                  "toParticipantId": %d,
                                  "amount": 100.00
                                }
                                """.formatted(annaId, annaId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 404 on deleting non-existent expense
        mockMvc.perform(delete("/api/groups/{id}/expenses/99999", groupId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void validationConstraintsRejectOversizedStringsGarbageNamesAndExcessiveAmounts() throws Exception {
        // 400 when group name > 100 chars
        String longGroupName = "Г".repeat(101);
        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "participants": ["Анна", "Иван"]
                                }
                                """.formatted(longGroupName)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        // 400 when participant name > 50 chars during group creation
        String longParticipantName = "У".repeat(51);
        mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Поход",
                                  "participants": ["%s", "Иван"]
                                }
                                """.formatted(longParticipantName)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        // 400 when participant name contains only punctuation/symbols during group creation
        for (String garbageName : new String[]{"---", "№%"}) {
            mockMvc.perform(post("/api/groups")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "name": "Поход",
                                      "participants": ["%s", "Иван"]
                                    }
                                    """.formatted(garbageName)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").isNotEmpty())
                    .andExpect(jsonPath("$.timestamp").isNotEmpty());
        }

        // Valid group with allowed punctuation/digits in participant names
        MvcResult created = mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Поездка",
                                  "participants": ["Анна-2", "Иван (СПб)"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode groupJson = objectMapper.readTree(created.getResponse().getContentAsString());
        long groupId = groupJson.get("id").asLong();
        long annaId = groupJson.get("participants").get(0).get("id").asLong();
        long ivanId = groupJson.get("participants").get(1).get("id").asLong();

        // 400 when adding participant with name > 50 chars
        mockMvc.perform(post("/api/groups/{id}/participants", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s"}
                                """.formatted(longParticipantName)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 when adding participant with only special characters
        for (String garbageName : new String[]{"---", "№%"}) {
            mockMvc.perform(post("/api/groups/{id}/participants", groupId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name": "%s"}
                                    """.formatted(garbageName)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").isNotEmpty());
        }

        // 400 when expense title > 100 chars
        String longExpenseTitle = "Т".repeat(101);
        mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "%s",
                                  "amount": 500.00,
                                  "payerId": %d,
                                  "participantIds": [%d, %d]
                                }
                                """.formatted(longExpenseTitle, annaId, annaId, ivanId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 when expense amount > 100000000.00
        mockMvc.perform(post("/api/groups/{id}/expenses", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Яхта",
                                  "amount": 100000000.01,
                                  "payerId": %d,
                                  "participantIds": [%d, %d]
                                }
                                """.formatted(annaId, annaId, ivanId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());

        // 400 when settlement amount > 100000000.00
        mockMvc.perform(post("/api/groups/{id}/settlements", groupId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromParticipantId": %d,
                                  "toParticipantId": %d,
                                  "amount": 100000000.01
                                }
                                """.formatted(ivanId, annaId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void corsAndPrivateNetworkAccessHeadersAreReturnedOnPreflightAndRequests() throws Exception {
        String origin = "https://egor-mushketov.github.io";

        mockMvc.perform(options("/api/groups")
                        .header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type")
                        .header("Access-Control-Request-Private-Network", "true"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(header().string("Access-Control-Allow-Private-Network", "true"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")));

        mockMvc.perform(get("/api/health")
                        .header("Origin", origin)
                        .header("Access-Control-Request-Private-Network", "true"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(header().string("Access-Control-Allow-Private-Network", "true"));
    }
}
