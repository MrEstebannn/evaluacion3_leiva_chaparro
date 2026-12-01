package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.repository.local.toEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomRepositoriesTest {
    private val requester = DemoAccounts.users.first { it.role == Role.REQUESTER }
    private val otherRequester = DemoAccounts.users.first { it.role == Role.REQUESTER && it.id != requester.id }
    private val operator = DemoAccounts.users.first { it.role == Role.OPERATOR }
    private val otherOperator = DemoAccounts.users.first { it.role == Role.OPERATOR && it.id != operator.id }
    private val supervisor = DemoAccounts.users.first { it.role == Role.SUPERVISOR }

    @Test fun localTicketCreationValidatesPermissionsAndWritesHistory() = runBlocking {
        val db = FakeLocalDatabase()
        val repository = RoomTicketRepository(db) { 50_000L }
        val draft = NewTicketDraft("  Terminal sin red  ", "  No conecta a la red.  ", Category.STORE, Priority.HIGH, "  Sucursal Maipú  ")

        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.createTicket(operator, draft))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), repository.createTicket(requester, draft.copy(title = "  ")))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), repository.createTicket(requester, draft.copy(description = "corta")))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), repository.createTicket(requester, draft.copy(branch = " ")))

        val created = repository.createTicket(requester, draft)
        assertEquals(AppResult.Success("PNL-0001"), created)
        val saved = repository.observeTicket("PNL-0001").first()!!
        assertEquals("Terminal sin red", saved.title)
        assertEquals("No conecta a la red.", saved.description)
        assertEquals("Sucursal Maipú", saved.branch)
        assertEquals(50_000L, saved.createdAt)
        assertEquals(1, repository.observeHistory(saved.id).first().size)
    }

    @Test fun seedRunsOnceAndObservationAppliesRoleVisibility() = runBlocking {
        val db = FakeLocalDatabase()
        val repository = RoomTicketRepository(db) { 100_000L }
        repository.seedIfEmpty()
        val all = repository.observeTickets(DemoAccounts.users.first { it.role == Role.SUPERVISOR }).first()
        assertEquals(24, all.size)
        repository.seedIfEmpty()
        assertEquals(24, repository.observeTickets(supervisor).first().size)
        assertTrue(repository.observeTickets(requester).first().all { it.requesterEmail == requester.email })
        assertNull(repository.observeTicket("missing").first())
        assertTrue(repository.observeHistory("missing").first().isEmpty())
    }

    @Test fun statusTransitionsCheckExistenceVisibilityPermissionAndNote() = runBlocking {
        val db = FakeLocalDatabase()
        val repository = RoomTicketRepository(db) { 75_000L }
        db.ticketDao().upsert(ticket("PNL-0001").toEntity())
        db.ticketDao().upsert(ticket("PNL-0002", requesterEmail = otherRequester.email).toEntity())
        db.ticketDao().upsert(ticket("PNL-0003", assigneeEmail = otherOperator.email).toEntity())

        assertEquals(AppResult.Failure(AppError.NOT_FOUND), repository.changeStatus(operator, "missing", TicketStatus.ASSIGNED, "nota válida"))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.changeStatus(otherRequester, "PNL-0001", TicketStatus.ASSIGNED, "nota válida"))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.changeStatus(requester, "PNL-0001", TicketStatus.ASSIGNED, "nota válida"))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.changeStatus(operator, "PNL-0003", TicketStatus.IN_PROGRESS, "nota válida"))
        assertEquals(AppResult.Failure(AppError.INVALID_TRANSITION), repository.changeStatus(operator, "PNL-0001", TicketStatus.CLOSED, "nota válida"))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), repository.changeStatus(operator, "PNL-0001", TicketStatus.ASSIGNED, " x "))

        assertEquals(AppResult.Success(Unit), repository.changeStatus(operator, "PNL-0001", TicketStatus.ASSIGNED, "  Inicio de revisión  "))
        val assigned = repository.observeTicket("PNL-0001").first()!!
        assertEquals(TicketStatus.ASSIGNED, assigned.status)
        assertEquals(operator.email, assigned.assigneeEmail)
        val entry = repository.observeHistory("PNL-0001").first().single()
        assertEquals("NEW>ASSIGNED", entry.detail)
        assertEquals("Inicio de revisión", entry.note)
    }

    @Test fun assignmentChecksSupervisorAndStoresAssigneeAndHistory() = runBlocking {
        val db = FakeLocalDatabase()
        val repository = RoomTicketRepository(db) { 90_000L }
        db.ticketDao().upsert(ticket("PNL-0001").toEntity())
        db.ticketDao().upsert(ticket("PNL-0002", status = TicketStatus.CLOSED).toEntity())

        assertEquals(AppResult.Failure(AppError.NOT_FOUND), repository.assignTicket(supervisor, "missing", operator.id))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.assignTicket(requester, "PNL-0001", operator.id))
        assertEquals(AppResult.Failure(AppError.NOT_FOUND), repository.assignTicket(supervisor, "PNL-0001", 999L))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.assignTicket(supervisor, "PNL-0002", operator.id))

        assertEquals(AppResult.Success(Unit), repository.assignTicket(supervisor, "PNL-0001", operator.id))
        val assigned = repository.observeTicket("PNL-0001").first()!!
        assertEquals(TicketStatus.ASSIGNED, assigned.status)
        assertEquals(operator.email, assigned.assigneeEmail)
        assertEquals(operator.name, repository.observeHistory("PNL-0001").first().single().detail)
    }

    @Test fun localCommentsValidateTicketAccessAndPersistTrimmedText() = runBlocking {
        val db = FakeLocalDatabase()
        val tickets = RoomTicketRepository(db)
        db.ticketDao().upsert(ticket("PNL-0001").toEntity())
        val comments = RoomCommentRepository(db, tickets) { 12_345L }

        assertEquals(AppResult.Failure(AppError.NOT_FOUND), comments.addComment(requester, "missing", "un comentario"))
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), comments.addComment(otherRequester, "PNL-0001", "un comentario"))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), comments.addComment(requester, "PNL-0001", "ab"))
        assertEquals(AppResult.Failure(AppError.INVALID_INPUT), comments.addComment(requester, "PNL-0001", "x".repeat(501)))

        assertEquals(AppResult.Success(Unit), comments.addComment(requester, "PNL-0001", "  Nota local  "))
        val saved = comments.observeComments(requester, "PNL-0001").first().single()
        assertEquals("Nota local", saved.text)
        assertEquals(requester.email, saved.authorEmail)
        assertEquals(12_345L, saved.createdAt)
    }

    private fun ticket(
        id: String,
        requesterEmail: String = requester.email,
        assigneeEmail: String? = null,
        status: TicketStatus = TicketStatus.NEW
    ) = Ticket(
        id, "Falla en caja", "La caja no procesa pagos.", Category.STORE, Priority.HIGH,
        status, "Sucursal Maipú", requesterEmail,
        DemoAccounts.users.first { it.email == requesterEmail }.name,
        assigneeEmail, DemoAccounts.users.firstOrNull { it.email == assigneeEmail }?.name,
        1_000L, 1_000L
    )
}
