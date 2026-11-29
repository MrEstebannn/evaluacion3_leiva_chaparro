package cl.panalsuite.comments;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:comments")
@AutoConfigureMockMvc
class CommentsWorkflowTest {
    /** Doble del servicio de solicitudes: dice quién ve cada ticket, sin abrir la red. */
    static class FakeTickets implements TicketGateway {
        final Map<String, Set<String>> visibleTo = new ConcurrentHashMap<>();
        volatile boolean down;

        @Override
        public void requireVisible(String ticketId, DemoAccount actor, String authorization) {
            if (down) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            Set<String> allowed = visibleTo.get(ticketId);
            if (allowed == null || !allowed.contains(actor.email())) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @TestConfiguration
    static class Config {
        @Bean @Primary FakeTickets fakeTickets() { return new FakeTickets(); }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired FakeTickets fake;
    @Autowired JdbcTemplate db;

    final String ticket = "PS-11111111-1111-1111-1111-111111111111";
    final String path = "/api/tickets/" + ticket + "/comments";

    @BeforeEach void reset() {
        db.update("DELETE FROM comments");
        fake.down = false;
        fake.visibleTo.clear();
        fake.visibleTo.put(ticket, Set.of("solicitante@panalbit.test", "resolutor@panalbit.test",
                "supervisor@panalbit.test", "gerencia@panalbit.test", "admin@panalbit.test"));
    }

    MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String login) {
        String pair = login + "@panalbit.test:Demo1234!";
        return request.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8)))
                .contentType(MediaType.APPLICATION_JSON);
    }

    String body(String text) throws Exception { return json.writeValueAsString(Map.of("text", text)); }

    @Test void requiresValidCredentials() throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", "Basic ???")).andExpect(status().isUnauthorized());
    }

    @Test void storesAuthorDateAndTextAndListsInOrder() throws Exception {
        mvc.perform(as(post(path), "solicitante").content(body("  Revisión programada  ")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.ticketId").value(ticket))
            .andExpect(jsonPath("$.authorName").value("Sofía Rojas"))
            .andExpect(jsonPath("$.authorEmail").value("solicitante@panalbit.test"))
            .andExpect(jsonPath("$.text").value("Revisión programada"))
            .andExpect(jsonPath("$.createdAt").isNumber());
        mvc.perform(as(post(path), "resolutor").content(body("Voy en camino"))).andExpect(status().isCreated());
        mvc.perform(as(get(path), "supervisor")).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].authorName").value("Sofía Rojas"))
            .andExpect(jsonPath("$[1].authorName").value("Diego Pérez"));
    }

    @Test void validatesLengthBetween3And500() throws Exception {
        mvc.perform(as(post(path), "solicitante").content(body("ab"))).andExpect(status().isBadRequest());
        mvc.perform(as(post(path), "solicitante").content(body("   "))).andExpect(status().isBadRequest());
        mvc.perform(as(post(path), "solicitante").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(as(post(path), "solicitante").content(body("x".repeat(501)))).andExpect(status().isBadRequest());
        mvc.perform(as(post(path), "solicitante").content(body("abc"))).andExpect(status().isCreated());
        mvc.perform(as(post(path), "solicitante").content(body("x".repeat(500)))).andExpect(status().isCreated());
    }

    @Test void onlyRequesterOperatorAndSupervisorCanComment() throws Exception {
        mvc.perform(as(post(path), "gerencia").content(body("Quiero opinar"))).andExpect(status().isForbidden());
        mvc.perform(as(post(path), "admin").content(body("Quiero opinar"))).andExpect(status().isForbidden());
        mvc.perform(as(get(path), "gerencia")).andExpect(status().isOk());
    }

    @Test void hidesCommentsFromAccountsThatCannotSeeTheTicket() throws Exception {
        mvc.perform(as(post(path), "solicitante").content(body("Solo para mí"))).andExpect(status().isCreated());
        mvc.perform(as(get(path), "solicitante2")).andExpect(status().isNotFound());
        mvc.perform(as(post(path), "solicitante2").content(body("Intruso"))).andExpect(status().isNotFound());
    }

    @Test void failsClosedWhenTicketServiceIsDown() throws Exception {
        fake.down = true;
        mvc.perform(as(get(path), "solicitante")).andExpect(status().isServiceUnavailable());
        mvc.perform(as(post(path), "solicitante").content(body("Con servicio caído"))).andExpect(status().isServiceUnavailable());
        fake.down = false;
        mvc.perform(as(get(path), "solicitante")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void adminCleanupRemovesCommentsOfDeletedTicket() throws Exception {
        mvc.perform(as(post(path), "solicitante").content(body("Se borrará"))).andExpect(status().isCreated());
        mvc.perform(as(delete(path), "supervisor")).andExpect(status().isForbidden());
        mvc.perform(as(delete(path), "admin")).andExpect(status().isNoContent());
        mvc.perform(as(get(path), "solicitante")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void realGatewayReportsServiceUnavailableWhenTicketsIsUnreachable() {
        RestTicketGateway gateway = new RestTicketGateway("http://127.0.0.1:1");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> gateway.requireVisible(ticket, DemoAccount.ALL.get(0), "Basic x"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }
}
