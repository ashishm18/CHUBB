package com.chubb.claims.claim;

import com.chubb.claims.events.OutboxRelay;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end through HTTP, security, the domain, the outbox and the (in-process) event consumers,
 * against the seeded demo data.
 */
@SpringBootTest(properties = "app.events.relay-interval-ms=3600000") // drive the relay manually
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClaimWorkflowIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired OutboxRelay relay;

    @Test
    void fullLifecycle_claimantToSettlement_updatesNotificationsAndExposure() throws Exception {
        String alice = login("alice");
        String hannah = login("hannah");
        relay.publishPending();
        JsonNode before = body(getOk("/api/exposure/summary", hannah));

        // Claimant lodges a claim on her motor policy
        String policyId = body(getOk("/api/policies/mine", alice)).get(0).get("id").asText();
        JsonNode created = body(mvc.perform(MockMvcRequestBuilders.post("/api/claims").header("Authorization", "Bearer " + alice)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"policyId":"%s","incidentDate":"%s","incidentLocation":"George St, Sydney",
                         "description":"Reversed into a bollard in a carpark","estimatedLoss":3200}
                        """.formatted(policyId, LocalDate.now().minusDays(1))))
                .andExpect(status().isCreated()));
        String id = created.get("summary").get("id").asText();
        assertThat(created.get("summary").get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(created.get("summary").get("reserveAmount").isNull()).as("reserve hidden from claimant").isTrue();
        assertThat(created.get("allowedActions").toString()).contains("WITHDRAW");

        // Handler picks it up, asks for info
        assertThat(body(act(id, "/assign", hannah, "{}")).get("summary").get("status").asText()).isEqualTo("UNDER_REVIEW");
        act(id, "/info-request", hannah, "{\"message\":\"Please send photos\"}");
        relay.publishPending();
        assertThat(body(getOk("/api/notifications", alice)).get("items").toString()).contains("More information is needed");

        // Claimant responds; handler adds an internal note, approves and settles
        act(id, "/info-response", alice, "{\"message\":\"Photos attached\"}");
        act(id, "/notes", hannah, "{\"message\":\"Looks legitimate\",\"internal\":true}");
        act(id, "/approve", hannah, "{\"amount\":3000,\"reason\":\"Quote verified\"}");
        JsonNode settled = body(act(id, "/settle", hannah, "{\"paymentReference\":\"PAY-1\"}"));
        assertThat(settled.get("summary").get("status").asText()).isEqualTo("SETTLED");

        // Claimant cannot see internal notes
        JsonNode aliceView = body(getOk("/api/claims/" + id, alice));
        assertThat(aliceView.get("activities").toString()).doesNotContain("Looks legitimate");

        // Events -> projections
        relay.publishPending();
        JsonNode after = body(getOk("/api/exposure/summary", hannah));
        assertThat(after.get("claimsByStatus").get("SETTLED").asInt())
                .isEqualTo(before.get("claimsByStatus").get("SETTLED").asInt() + 1);
        assertThat(after.get("pendingEvents").asInt()).isZero();
        assertThat(body(getOk("/api/notifications", alice)).get("items").toString()).contains("Payment of AUD 3000");
    }

    @Test
    void claimantCannotSeeOtherPeoplesClaims() throws Exception {
        String ben = login("ben");
        String alice = login("alice");
        String aliceClaim = body(getOk("/api/claims/mine", alice)).get(0).get("id").asText();
        mvc.perform(MockMvcRequestBuilders.get("/api/claims/" + aliceClaim).header("Authorization", "Bearer " + ben)).andExpect(status().isNotFound());
        mvc.perform(MockMvcRequestBuilders.get("/api/staff/claims/queue").header("Authorization", "Bearer " + ben)).andExpect(status().isForbidden());
    }

    @Test
    void handlerCannotApproveAboveAuthorityLimit_managerCan() throws Exception {
        String hannah = login("hannah");   // limit 20,000
        String maria = login("maria");     // manager, limit 250,000
        // Alice's property claim (estimate 18,500) is unassigned in the seed data
        JsonNode queue = body(getOk("/api/staff/claims/queue", hannah)).get("items");
        String id = null;
        for (JsonNode c : queue) if (c.get("productType").asText().equals("PROPERTY")) id = c.get("id").asText();
        act(id, "/assign", hannah, "{}");
        mvc.perform(MockMvcRequestBuilders.post("/api/claims/" + id + "/approve").header("Authorization", "Bearer " + hannah)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":25000}"))
                .andExpect(status().isForbidden());
        assertThat(body(act(id, "/approve", maria, "{\"amount\":25000}")).get("summary").get("status").asText())
                .isEqualTo("APPROVED");
    }

    @Test
    void invalidTransitionIs422_andSecondPickupIs403() throws Exception {
        String hannah = login("hannah");
        String henry = login("henry");
        String id = body(getOk("/api/staff/claims/queue", hannah)).get("items").get(0).get("id").asText();
        mvc.perform(MockMvcRequestBuilders.post("/api/claims/" + id + "/settle").header("Authorization", "Bearer " + login("maria"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"X\"}"))
                .andExpect(status().isUnprocessableEntity());
        act(id, "/assign", hannah, "{}");
        mvc.perform(MockMvcRequestBuilders.post("/api/claims/" + id + "/assign").header("Authorization", "Bearer " + henry)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void workloadShowsOverdueUnassignedFromSeed() throws Exception {
        JsonNode w = body(getOk("/api/staff/workload", login("maria")));
        assertThat(w.get("unassignedOverdue").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(w.get("handlers").size()).isEqualTo(3);
    }

    @Test
    void seededStateIsPersisted_andMatchesTheEventBuiltProjection() throws Exception {
        String hannah = login("hannah");
        relay.publishPending();
        // Hannah owns 2 open claims in the seed (one under review, one awaiting info)
        JsonNode mine = body(getOk("/api/staff/claims?assignee=me&openOnly=true", hannah));
        assertThat(mine.get("totalItems").asInt()).isEqualTo(2);
        // Source of truth and projection agree on every status count
        JsonNode exposure = body(getOk("/api/exposure/summary", hannah));
        for (String s : new String[]{"SUBMITTED", "UNDER_REVIEW", "AWAITING_INFO", "APPROVED", "SETTLED", "REJECTED"}) {
            int inDb = body(getOk("/api/staff/claims?status=" + s, hannah)).get("totalItems").asInt();
            assertThat(exposure.get("claimsByStatus").get(s).asInt()).as(s).isEqualTo(inDb);
        }
    }

    // ---------- helpers ----------
    private String login(String user) throws Exception {
        return body(mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"password\"}".formatted(user)))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    private ResultActions getOk(String url, String token) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(url)
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    private ResultActions act(String claimId, String action, String token, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders
                        .post("/api/claims/" + claimId + action)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
