package cl.panalsuite.tickets;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:cleanup")
@AutoConfigureMockMvc
class TicketDeleteCleanupTest {
    /** Doble del servicio de comentarios: registra las llamadas y puede simular que está caído. */
    static class FakeComments implements CommentsCleanup {
        final List<String> calls = new ArrayList<>();
        volatile boolean down;

        @Override
        public void deleteComments(String ticketId, String authorization) {
            calls.add(ticketId + "|" + authorization);
            if (down) throw new IllegalStateException("servicio de comentarios caído");
        }
    }

    @TestConfiguration
    static class Config {
        @Bean @Primary FakeComments fakeComments() { return new FakeComments(); }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired FakeComments fake;

    @BeforeEach void reset() {
        fake.calls.clear();
        fake.down = false;
    }

    String basic(String login) {
        String pair = login + "@panalbit.test:Demo1234!";
        return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
    }

    MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String login) {
        return request.header("Authorization", basic(login)).contentType(MediaType.APPLICATION_JSON);
    }

    String createTicket() throws Exception {
        String key = UUID.randomUUID().toString();
        String draft = json.writeValueAsString(Map.of("requestId", key, "title", "Terminal sin red",
            "description", "El terminal no responde desde la apertura.", "priority", "HIGH",
            "category", "STORE", "branch", "Sucursal Maipú"));
        mvc.perform(as(post("/api/tickets"), "solicitante").content(draft)).andExpect(status().isCreated());
        return "PS-" + key;
    }

    @Test void deletingATicketAsksTheCommentsServiceToCleanUpWithTheAdminAccount() throws Exception {
        String id = createTicket();
        mvc.perform(as(delete("/api/tickets/" + id), "admin")).andExpect(status().isNoContent());
        assertEquals(List.of(id + "|" + basic("admin")), fake.calls);
        mvc.perform(as(get("/api/tickets/" + id), "admin")).andExpect(status().isNotFound());
    }

    @Test void ticketIsStillDeletedWhenTheCommentsServiceIsDown() throws Exception {
        String id = createTicket();
        fake.down = true;
        mvc.perform(as(delete("/api/tickets/" + id), "admin")).andExpect(status().isNoContent());
        assertEquals(1, fake.calls.size());
        mvc.perform(as(get("/api/tickets/" + id), "admin")).andExpect(status().isNotFound());
    }

    @Test void rejectedOrUnknownDeletionsDoNotTouchTheCommentsService() throws Exception {
        String id = createTicket();
        mvc.perform(as(delete("/api/tickets/" + id), "solicitante")).andExpect(status().isForbidden());
        mvc.perform(as(delete("/api/tickets/PS-no-existe"), "admin")).andExpect(status().isNotFound());
        assertEquals(0, fake.calls.size());
        mvc.perform(as(get("/api/tickets/" + id), "solicitante")).andExpect(status().isOk());
    }

    @Test void realClientFailsWhenTheCommentsServiceIsUnreachable() {
        RestCommentsCleanup cleanup = new RestCommentsCleanup("http://127.0.0.1:1");
        assertThrows(RuntimeException.class, () -> cleanup.deleteComments("PS-demo", basic("admin")));
    }
}
