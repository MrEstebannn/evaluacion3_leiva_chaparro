package cl.panalsuite.tickets;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:workflow")
@AutoConfigureMockMvc
class TicketWorkflowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    final String tickets = "/api/tickets";

    MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String login) {
        String pair = login + "@panalbit.test:Demo1234!";
        return request.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8)))
                .contentType(MediaType.APPLICATION_JSON);
    }

    String draft(String key) throws Exception {
        return json.writeValueAsString(Map.of("requestId", key, "title", "Terminal sin red",
            "description", "El terminal no responde desde la apertura.", "priority", "HIGH",
            "category", "STORE", "branch", "Sucursal Maipú"));
    }

    @Test void validatesCredentialsRoleAndDraft() throws Exception {
        mvc.perform(get(tickets)).andExpect(status().isUnauthorized());
        mvc.perform(get(tickets).header("Authorization", "Basic ???")).andExpect(status().isUnauthorized());
        mvc.perform(as(post(tickets), "admin").content(draft(UUID.randomUUID().toString()))).andExpect(status().isForbidden());
        mvc.perform(as(post(tickets), "solicitante").content("{}")).andExpect(status().isBadRequest());
    }

    @Test void createsAssignsChangesAndDeletesPersistedTicket() throws Exception {
        String key = UUID.randomUUID().toString();
        String id = "PS-" + key;
        String path = tickets + "/" + id;
        String body = draft(key);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(as(post(tickets), "solicitante").content(body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticket.id").value(id)).andExpect(jsonPath("$.history.length()").value(1));
        }
        mvc.perform(as(get(tickets), "solicitante")).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(as(get(tickets), "solicitante2")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(as(get(path), "solicitante2")).andExpect(status().isNotFound());
        mvc.perform(as(put(path + "/assignee"), "supervisor").content("{\"assigneeId\":3}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.ticket.status").value("ASSIGNED"));
        String change = "{\"status\":\"IN_PROGRESS\",\"note\":\"Revisión de red\"}";
        mvc.perform(as(put(path + "/status"), "resolutor2").content(change)).andExpect(status().isNotFound());
        mvc.perform(as(put(path + "/status"), "resolutor").content(change)).andExpect(status().isOk())
            .andExpect(jsonPath("$.history.length()").value(3));
        mvc.perform(as(put(path + "/status"), "resolutor").content(change)).andExpect(status().isConflict());
        mvc.perform(as(get(path), "supervisor")).andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"));
        mvc.perform(as(delete(path), "solicitante")).andExpect(status().isForbidden());
        mvc.perform(as(delete(path), "admin")).andExpect(status().isNoContent());
        mvc.perform(as(get(path), "admin")).andExpect(status().isNotFound());
    }
}
