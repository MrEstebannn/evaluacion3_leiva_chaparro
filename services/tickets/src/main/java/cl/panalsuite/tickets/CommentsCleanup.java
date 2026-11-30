package cl.panalsuite.tickets;

/** Puerta hacia el servicio de comentarios. En los tests se reemplaza por un doble. */
interface CommentsCleanup {
    /** Pide al servicio de comentarios borrar los de una solicitud eliminada. Lanza una excepción si falla. */
    void deleteComments(String ticketId, String authorization);
}
