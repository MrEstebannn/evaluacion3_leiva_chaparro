package cl.panalsuite.tickets;

record Ticket(String id, String title, String description, String category, String priority,
              String status, String branch, String requesterEmail, String requesterName,
              String assigneeEmail, String assigneeName, long createdAt, long updatedAt) {}
