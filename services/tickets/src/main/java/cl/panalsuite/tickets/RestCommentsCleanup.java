package cl.panalsuite.tickets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class RestCommentsCleanup implements CommentsCleanup {
    private final RestClient client;

    RestCommentsCleanup(@Value("${comments.url}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2_000);
        factory.setReadTimeout(3_000);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public void deleteComments(String ticketId, String authorization) {
        // Se reenvía la cuenta administradora que eliminó la solicitud: el servicio de comentarios solo acepta ADMIN.
        client.delete().uri("/api/tickets/{id}/comments", ticketId)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .retrieve().toBodilessEntity();
    }
}
