package cl.panalsuite.comments;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static cl.panalsuite.comments.DemoAccount.Role.ADMIN;

@RestController
@RequestMapping("/api/tickets/{ticketId}/comments")
class CommentController {
    record NewComment(String text) {}

    private static final int MIN = 3;
    private static final int MAX = 500;
    private static final DataClassRowMapper<Comment> COMMENTS = new DataClassRowMapper<>(Comment.class);

    private final JdbcTemplate db;
    private final TicketGateway tickets;
    private final SimpleJdbcInsert insert;

    CommentController(JdbcTemplate db, TicketGateway tickets) {
        this.db = db;
        this.tickets = tickets;
        this.insert = new SimpleJdbcInsert(db).withTableName("comments").usingGeneratedKeyColumns("id");
    }

    @GetMapping
    List<Comment> list(@RequestAttribute DemoAccount actor, @RequestHeader("Authorization") String authorization,
                       @PathVariable String ticketId) {
        tickets.requireVisible(ticketId, actor, authorization);
        return db.query("SELECT * FROM comments WHERE ticket_id=? ORDER BY created_at, id", COMMENTS, ticketId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Comment create(@RequestAttribute DemoAccount actor, @RequestHeader("Authorization") String authorization,
                   @PathVariable String ticketId, @RequestBody NewComment body) {
        require(actor.canComment(), HttpStatus.FORBIDDEN);
        String text = body == null || body.text() == null ? "" : body.text().strip();
        require(text.length() >= MIN && text.length() <= MAX, HttpStatus.BAD_REQUEST);
        tickets.requireVisible(ticketId, actor, authorization);
        long now = System.currentTimeMillis();
        long id = insert.executeAndReturnKey(Map.of("ticket_id", ticketId, "author_name", actor.name(),
                "author_email", actor.email(), "text", text, "created_at", now)).longValue();
        return new Comment(id, ticketId, actor.name(), actor.email(), text, now);
    }

    /** Limpieza al eliminar la solicitud (la llama el servicio de solicitudes con la cuenta administradora). */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAll(@RequestAttribute DemoAccount actor, @PathVariable String ticketId) {
        require(actor.role() == ADMIN, HttpStatus.FORBIDDEN);
        db.update("DELETE FROM comments WHERE ticket_id=?", ticketId);
    }

    private static void require(boolean valid, HttpStatus status) {
        if (!valid) throw new ResponseStatusException(status);
    }
}
