package cl.panalsuite.tickets;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static cl.panalsuite.tickets.DemoAccount.Role.*;

@RestController
@RequestMapping("/api/tickets")
@Transactional
class TicketController {
    record Draft(UUID requestId, String title, String description, String category, String priority, String branch) {}
    record StatusChange(String status, String note) {}
    record Assignment(long assigneeId) {}
    record Detail(Ticket ticket, List<HistoryEntry> history) {}

    private static final Set<String> CATEGORIES = Set.of("STORE", "PHARMACY", "SUPPLIER", "INFRASTRUCTURE", "INTERNAL_SUPPORT", "LEGAL");
    private static final Set<String> PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final DataClassRowMapper<Ticket> TICKETS = new DataClassRowMapper<>(Ticket.class);
    private static final DataClassRowMapper<HistoryEntry> HISTORY = new DataClassRowMapper<>(HistoryEntry.class);
    private static final Logger LOG = LoggerFactory.getLogger(TicketController.class);
    private final JdbcTemplate db;
    private final CommentsCleanup comments;

    TicketController(JdbcTemplate db, CommentsCleanup comments) {
        this.db = db;
        this.comments = comments;
    }

    @GetMapping
    List<Ticket> list(@RequestAttribute DemoAccount actor) {
        String order = " ORDER BY updated_at DESC, id";
        return switch (actor.role()) {
            case REQUESTER -> db.query("SELECT * FROM tickets WHERE requester_email=?" + order, TICKETS, actor.email());
            case OPERATOR -> db.query("SELECT * FROM tickets WHERE assignee_email IS NULL OR assignee_email=?" + order, TICKETS, actor.email());
            default -> db.query("SELECT * FROM tickets" + order, TICKETS);
        };
    }

    @GetMapping("/{id}")
    Detail get(@RequestAttribute DemoAccount actor, @PathVariable String id) {
        return detail(load(actor, id, false));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Detail create(@RequestAttribute DemoAccount actor, @RequestBody Draft draft) {
        require(actor.role() == REQUESTER, HttpStatus.FORBIDDEN);
        String title = field(draft.title(), 5, 80);
        String description = field(draft.description(), 10, 500);
        String branch = field(draft.branch(), 1, 120);
        require(draft.requestId() != null && draft.category() != null && CATEGORIES.contains(draft.category())
                && draft.priority() != null && PRIORITIES.contains(draft.priority()), HttpStatus.BAD_REQUEST);
        String id = "PS-" + draft.requestId();
        var previous = db.query("SELECT * FROM tickets WHERE id=?", TICKETS, id);
        if (!previous.isEmpty()) {
            Ticket existing = previous.get(0);
            require(actor.email().equals(existing.requesterEmail()) && title.equals(existing.title())
                    && description.equals(existing.description()) && branch.equals(existing.branch())
                    && draft.category().equals(existing.category()) && draft.priority().equals(existing.priority()),
                    HttpStatus.CONFLICT);
            return detail(existing);
        }
        long now = System.currentTimeMillis();
        db.update("""
            INSERT INTO tickets(id,title,description,category,priority,status,branch,requester_email,requester_name,created_at,updated_at)
            VALUES(?,?,?,?,?,'NEW',?,?,?,?,?)
            """, id, title, description, draft.category(), draft.priority(), branch, actor.email(), actor.name(), now, now);
        record(id, actor, "CREATED", "", null, now);
        return get(actor, id);
    }

    @PutMapping("/{id}/status")
    Detail changeStatus(@RequestAttribute DemoAccount actor, @PathVariable String id, @RequestBody StatusChange change) {
        Ticket ticket = load(actor, id, true);
        require(actor.role() == OPERATOR || actor.role() == SUPERVISOR, HttpStatus.FORBIDDEN);
        String target = field(change.status(), 1, 20);
        String note = field(change.note(), 5, 2000);
        boolean allowed = switch (ticket.status()) {
            case "NEW" -> target.equals("ASSIGNED") && actor.role() == OPERATOR;
            case "ASSIGNED" -> Set.of("IN_PROGRESS", "ON_HOLD").contains(target);
            case "IN_PROGRESS" -> Set.of("ON_HOLD", "RESOLVED").contains(target);
            case "ON_HOLD" -> target.equals("IN_PROGRESS");
            case "RESOLVED" -> Set.of("CLOSED", "IN_PROGRESS").contains(target);
            default -> false;
        };
        require(allowed, HttpStatus.CONFLICT);
        boolean take = target.equals("ASSIGNED");
        long now = System.currentTimeMillis();
        db.update("UPDATE tickets SET status=?,assignee_email=?,assignee_name=?,updated_at=? WHERE id=?",
            target, take ? actor.email() : ticket.assigneeEmail(), take ? actor.name() : ticket.assigneeName(), now, id);
        record(id, actor, "STATUS_CHANGED", ticket.status() + ">" + target, note, now);
        return get(actor, id);
    }

    @PutMapping("/{id}/assignee")
    Detail assign(@RequestAttribute DemoAccount actor, @PathVariable String id, @RequestBody Assignment change) {
        require(actor.role() == SUPERVISOR, HttpStatus.FORBIDDEN);
        Ticket ticket = load(actor, id, true);
        require(!Set.of("RESOLVED", "CLOSED").contains(ticket.status()), HttpStatus.CONFLICT);
        DemoAccount operator = DemoAccount.ALL.stream()
                .filter(a -> a.id() == change.assigneeId() && a.role() == OPERATOR)
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST));
        if (operator.email().equals(ticket.assigneeEmail())) return detail(ticket);
        long now = System.currentTimeMillis();
        db.update("UPDATE tickets SET status=?,assignee_email=?,assignee_name=?,updated_at=? WHERE id=?",
            ticket.status().equals("NEW") ? "ASSIGNED" : ticket.status(), operator.email(), operator.name(), now, id);
        record(id, actor, "ASSIGNED", operator.name(), null, now);
        return get(actor, id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestAttribute DemoAccount actor, @RequestHeader("Authorization") String authorization,
                @PathVariable String id) {
        require(actor.role() == ADMIN, HttpStatus.FORBIDDEN);
        require(db.update("DELETE FROM tickets WHERE id=?", id) == 1, HttpStatus.NOT_FOUND);
        // Los comentarios viven en otro servicio: se limpian solo si este borrado se confirma (commit).
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { cleanComments(id, authorization); }
            });
        } else {
            cleanComments(id, authorization);
        }
    }

    /**
     * Mejor esfuerzo: si el servicio de comentarios está caído, la solicitud ya quedó eliminada y la respuesta
     * sigue siendo 204. Los comentarios huérfanos no se pueden leer, porque ese servicio comprueba aquí que la
     * solicitud exista y sea visible antes de responder.
     */
    private void cleanComments(String ticketId, String authorization) {
        try {
            comments.deleteComments(ticketId, authorization);
        } catch (RuntimeException e) {
            LOG.warn("Solicitud {} eliminada, pero no se pudieron limpiar sus comentarios: {}", ticketId, e.toString());
        }
    }

    private Ticket load(DemoAccount actor, String id, boolean lock) {
        var rows = db.query("SELECT * FROM tickets WHERE id=?" + (lock ? " FOR UPDATE" : ""), TICKETS, id);
        require(!rows.isEmpty() && actor.canView(rows.get(0)), HttpStatus.NOT_FOUND);
        return rows.get(0);
    }

    private Detail detail(Ticket ticket) {
        return new Detail(ticket, db.query("SELECT * FROM history WHERE ticket_id=? ORDER BY id DESC", HISTORY, ticket.id()));
    }

    private void record(String id, DemoAccount actor, String type, String detail, String note, long now) {
        db.update("INSERT INTO history(ticket_id,actor_name,type,detail,note,created_at) VALUES(?,?,?,?,?,?)",
            id, actor.name(), type, detail, note, now);
    }

    private static String field(String value, int min, int max) {
        require(value != null && value.strip().length() >= min && value.strip().length() <= max, HttpStatus.BAD_REQUEST);
        return value.strip();
    }

    private static void require(boolean valid, HttpStatus status) {
        if (!valid) throw new ResponseStatusException(status);
    }
}
