package com.example.evaluacion1

import com.example.evaluacion1.repository.remote.*
import androidx.room.Room
import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.repository.local.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoomWorkflowTest {
    @Test fun sessionEmailPersistsAndClears() = runBlocking {
        val store = SessionStore(RuntimeEnvironment.getApplication())
        store.save("demo@panalbit.test")
        assertEquals("demo@panalbit.test", store.savedEmail.first())
        store.clear()
        assertNull(store.savedEmail.first())
    }

    @Test fun remoteChangesUpdateTheRoomSnapshot() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val owner = DemoAccounts.users.first()
            val admin = DemoAccounts.users.last()
            val local = RoomTicketRepository(db)
            val id = "PS-test"
            val draft = NewTicketDraft("Caja caída", "Sin red desde ayer", Category.STORE, Priority.HIGH, "Maipú")
            var ticket = Ticket(id, draft.title, draft.description, draft.category, draft.priority, TicketStatus.NEW,
                draft.branch, owner.email, owner.name, null, null, 1L, 2L)
            var deleted = false
            val api = object : TicketApi {
                override suspend fun list(auth: String) = if (deleted) emptyList() else listOf(ticket)
                override suspend fun get(auth: String, id: String) = TicketDetail(ticket, emptyList())
                override suspend fun create(auth: String, draft: CreateTicketRequest) = get(auth, id)
                override suspend fun status(auth: String, id: String, change: StatusRequest): TicketDetail {
                    ticket = ticket.copy(status = change.status)
                    return get(auth, id)
                }
                override suspend fun assign(auth: String, id: String, assignment: AssignmentRequest) = get(auth, id)
                override suspend fun delete(auth: String, id: String) { deleted = true }
            }
            val repo = NetworkTicketRepository(db, local, api)
            assertEquals(AppResult.Success(id), repo.createTicket(owner, draft))
            assertTrue(repo.refresh(admin) is AppResult.Success)
            assertTrue(repo.refreshDetail(owner, id) is AppResult.Success)
            assertEquals(ticket, repo.observeTicket(id).first())
            assertTrue(repo.assignTicket(admin, id, 3) is AppResult.Success)
            assertTrue(repo.changeStatus(admin, id, TicketStatus.IN_PROGRESS, "En terreno") is AppResult.Success)
            assertEquals(TicketStatus.IN_PROGRESS, repo.observeTicket(id).first()?.status)
            assertTrue(repo.delete(owner, id) is AppResult.Failure)
            assertTrue(repo.delete(admin, id) is AppResult.Success)
            assertNull(repo.observeTicket(id).first())
            assertTrue(deleted)
        } finally {
            db.close()
        }
    }

    @Test fun existingInstallationKeepsTicketsHistoryAndComments() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val local = RoomTicketRepository(db)
            val comments = RoomCommentRepository(db, local)
            val users = DemoAccounts.users
            val owner = users.first()
            val operator = users.first { it.role == Role.OPERATOR }
            val supervisor = users.first { it.role == Role.SUPERVISOR }
            local.seedIfEmpty()
            local.seedIfEmpty()
            val draft = NewTicketDraft("Caja caída", "La caja dejó de funcionar", Category.STORE, Priority.HIGH, "Maipú")
            assertTrue(local.createTicket(operator, draft) is AppResult.Failure)
            assertTrue(local.createTicket(owner, draft.copy(title = "")) is AppResult.Failure)
            val id = (local.createTicket(owner, draft) as AppResult.Success).data
            assertTrue(local.observeTickets(owner).first().any { it.id == id })
            assertTrue(local.assignTicket(owner, id, operator.id) is AppResult.Failure)
            assertTrue(local.assignTicket(supervisor, id, operator.id) is AppResult.Success)
            assertTrue(local.changeStatus(operator, id, TicketStatus.CLOSED, "revisión") is AppResult.Failure)
            assertTrue(local.changeStatus(operator, id, TicketStatus.IN_PROGRESS, "Inicio revisión") is AppResult.Success)
            assertEquals(TicketStatus.IN_PROGRESS, local.observeTicket(id).first()?.status)
            assertEquals(3, local.observeHistory(id).first().size)
            assertTrue(comments.addComment(owner, id, "x") is AppResult.Failure)
            assertTrue(comments.addComment(owner, id, "Continuar mañana") is AppResult.Success)
            assertEquals("Continuar mañana", comments.observeComments(id).first().single().text)
        } finally {
            db.close()
        }
    }
}
