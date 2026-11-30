package cl.panalsuite.comments;

record Comment(long id, String ticketId, String authorName, String authorEmail, String text, long createdAt) {}
