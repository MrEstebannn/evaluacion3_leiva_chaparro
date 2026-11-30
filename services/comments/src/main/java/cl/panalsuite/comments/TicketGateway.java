package cl.panalsuite.comments;

/** Puerta hacia el servicio de solicitudes. En los tests se reemplaza por un doble. */
interface TicketGateway {
    /**
     * Comprueba que la cuenta puede ver la solicitud.
     * Lanza 404 si no existe o no es visible, 401 si el servicio rechaza las credenciales
     * y 503 si el servicio de solicitudes no responde.
     */
    void requireVisible(String ticketId, DemoAccount actor, String authorization);
}
