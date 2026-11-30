package cl.panalsuite.comments;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
class RestTicketGateway implements TicketGateway {
    private final RestClient client;

    RestTicketGateway(@Value("${tickets.url}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2_000);
        factory.setReadTimeout(3_000);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public void requireVisible(String ticketId, DemoAccount actor, String authorization) {
        try {
            // El servicio de solicitudes aplica canView(): si responde 200, la cuenta puede ver el ticket.
            client.get().uri("/api/tickets/{id}", ticketId)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            if (e.getStatusCode().value() == 401) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RestClientException e) {
            // Servicio caído, tiempo agotado o error 5xx: no se puede verificar el permiso, se falla cerrado.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
