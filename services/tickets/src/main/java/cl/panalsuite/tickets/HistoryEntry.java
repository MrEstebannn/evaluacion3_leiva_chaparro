package cl.panalsuite.tickets;

record HistoryEntry(long id, String ticketId, String actorName, String type, String detail,
                    String note, long createdAt) {}
