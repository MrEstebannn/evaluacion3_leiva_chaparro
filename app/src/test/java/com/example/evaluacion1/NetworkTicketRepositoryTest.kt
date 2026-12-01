package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.repository.local.toEntity
import com.example.evaluacion1.repository.local.toModel
import com.example.evaluacion1.repository.remote.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class NetworkTicketRepositoryTest {
    private val requester = DemoAccounts.users.first { it.role == Role.REQUESTER }
    private val operator = DemoAccounts.users.first { it.role == Role.OPERATOR }
    private val supervisor = DemoAccounts.users.first { it.role == Role.SUPERVISOR }
    private val admin = DemoAccounts.users.first { it.role == Role.ADMIN }

    @Test fun refreshStoresRemoteSnapshotAndEvictsMissingRemoteTicketsOnly() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val stale = ticket("PS-stale")
        val legacy = ticket("PNL-0001")
        db.ticketDao().upsert(stale.toEntity())
        db.ticketDao().upsert(legacy.toEntity())
        val current = ticket("PS-current")
        val api = FakeTicketApi().apply { details[current.id] = TicketDetail(current, listOf(history(current.id))) }
        val repository = NetworkTicketRepository(db, local, api)

        assertEquals(AppResult.Success(Unit), repository.refresh(supervisor))
        assertEquals(listOf(current.id, legacy.id).toSet(), repository.observeTickets(supervisor).first().map { it.id }.toSet())
        assertEquals(null, repository.observeTicket(stale.id).first())
        assertEquals(1, api.listCalls)
        assertEquals("Basic ", api.lastAuth?.take(6))
    }

    @Test fun refreshAndDetailMapFailuresAndSkipRemoteCallForLegacyIds() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val api = FakeTicketApi()
        val repository = NetworkTicketRepository(db, local, api)
        api.listFailure = IOException("offline")
        assertEquals(AppResult.Failure(AppError.SERVICE_UNAVAILABLE), repository.refresh(supervisor))

        assertEquals(AppResult.Success(Unit), repository.refreshDetail(requester, "PNL-0001"))
        assertEquals(0, api.getCalls)

        val available = ticket("PS-available")
        api.details[available.id] = TicketDetail(available, listOf(history(available.id)))
        assertEquals(AppResult.Success(Unit), repository.refreshDetail(supervisor, available.id))
        assertEquals(available.id, repository.observeTicket(available.id).first()?.id)

        val remote = ticket("PS-missing")
        db.ticketDao().upsert(remote.toEntity())
        api.getFailures[remote.id] = httpError(404)
        assertEquals(AppResult.Failure(AppError.NOT_FOUND), repository.refreshDetail(supervisor, remote.id))
        assertEquals(null, repository.observeTicket(remote.id).first())
        assertEquals(2, api.getCalls)
    }

    @Test fun createReusesRequestIdAfterNetworkFailureThenCachesTheResponse() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val api = FakeTicketApi().apply { failNextCreate = true }
        val repository = NetworkTicketRepository(db, local, api)
        val draft = NewTicketDraft("Caja sin red", "La caja no puede conectarse.", Category.STORE, Priority.HIGH, "Sucursal Maipú")

        val id = (repository.createTicket(requester, draft) as AppResult.Success).data
        assertEquals(LocalDelivery.PENDING, repository.observeTicket(id).first()?.localDelivery)
        assertTrue(repository.observeTickets(operator).first().isEmpty())
        val restarted = NetworkTicketRepository(db, local, api)
        assertEquals(AppResult.Success(Unit), restarted.refreshDetail(requester, id))
        assertEquals(0, api.getCalls)
        assertEquals(AppResult.Success(Unit), restarted.refresh(requester))
        assertEquals(AppResult.Success(Unit), restarted.retryCreate(id))
        assertEquals(2, api.createRequestIds.size)
        assertEquals(api.createRequestIds.first(), api.createRequestIds.last())
        assertEquals(null, repository.observeTicket(id).first()?.localDelivery)
        assertTrue(id.startsWith("PS-"))
        assertEquals(id, repository.observeTicket(id).first()?.id)
        assertEquals(1, repository.observeHistory(id).first().size)
    }

    @Test fun lostCreateResponseAndConcurrentRetriesDeliverOneTicket() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val api = FakeTicketApi().apply { loseCreateResponse = true }
        val scheduled = mutableListOf<String>()
        val repository = NetworkTicketRepository(db, local, api, scheduled::add)
        val draft = NewTicketDraft("Corte de red", "Se interrumpió la conexión.", Category.STORE, Priority.HIGH, "Bodega")
        val id = (repository.createTicket(requester, draft) as AppResult.Success).data
        assertEquals(listOf(id), scheduled)
        val restarted = NetworkTicketRepository(db, local, api, scheduled::add)
        restarted.schedulePendingCreates()
        assertEquals(listOf(id, id), scheduled)
        kotlinx.coroutines.coroutineScope {
            launch { restarted.retryCreate(id) }
            launch { restarted.retryCreate(id) }
        }
        assertEquals(setOf(id), api.details.keys)
        assertEquals(2, api.createRequestIds.size)
        assertEquals(1, api.createRequestIds.distinct().size)
        assertEquals(null, db.ticketDao().getById(id)?.localDelivery)
    }

    @Test fun rejectedQueuedCreateIsRetainedWithoutFurtherAutomaticAttempts() = runBlocking {
        val db = FakeLocalDatabase()
        val api = FakeTicketApi().apply { failNextCreate = true }
        val repository = NetworkTicketRepository(db, RoomTicketRepository(db), api)
        val draft = NewTicketDraft("Falla de red", "La terminal está sin red.", Category.STORE, Priority.HIGH, "Bodega")
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.createTicket(operator, draft))
        val id = (repository.createTicket(requester, draft) as AppResult.Success).data
        api.createFailure = httpError(403)
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.retryCreate(id))
        assertEquals(LocalDelivery.REJECTED, db.ticketDao().getById(id)?.localDelivery)
        assertTrue(db.ticketDao().pendingCreates().isEmpty())
        assertTrue(repository.observeTickets(admin).first().isEmpty())
        assertEquals(AppResult.Success(Unit), repository.retryCreate(id))
        assertEquals(2, api.createRequestIds.size)
    }

    @Test fun remoteMutationsUseApiAndLegacyMutationsDelegateToRoom() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db) { 10_000L }
        val remote = ticket("PS-remote")
        val api = FakeTicketApi().apply { details[remote.id] = TicketDetail(remote, listOf(history(remote.id))) }
        val repository = NetworkTicketRepository(db, local, api)
        db.ticketDao().upsert(remote.toEntity())

        assertEquals(AppResult.Success(Unit), repository.assignTicket(supervisor, remote.id, operator.id))
        assertEquals(operator.email, repository.observeTicket(remote.id).first()?.assigneeEmail)
        assertEquals(1, api.assignCalls)
        assertEquals(AppResult.Success(Unit), repository.changeStatus(operator, remote.id, TicketStatus.IN_PROGRESS, "Comienza revisión"))
        assertEquals(TicketStatus.IN_PROGRESS, repository.observeTicket(remote.id).first()?.status)
        assertEquals(1, api.statusCalls)

        val localResult = local.createTicket(requester, NewTicketDraft("Impresora falla", "No imprime boletas ahora.", Category.STORE, Priority.MEDIUM, "Sucursal Centro"))
        val localId = (localResult as AppResult.Success).data
        assertEquals(AppResult.Success(Unit), repository.changeStatus(operator, localId, TicketStatus.ASSIGNED, "Tomo el caso"))
        assertEquals(operator.email, repository.observeTicket(localId).first()?.assigneeEmail)
        assertEquals(AppResult.Success(Unit), repository.assignTicket(supervisor, localId, otherOperatorId()))
        assertEquals(otherOperator().email, repository.observeTicket(localId).first()?.assigneeEmail)
        assertEquals(1, api.assignCalls)
        assertEquals(1, api.statusCalls)
    }

    @Test fun deleteRequiresAdminAndPreservesCacheOnServiceError() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val remote = ticket("PS-delete")
        val api = FakeTicketApi().apply { details[remote.id] = TicketDetail(remote, emptyList()) }
        val repository = NetworkTicketRepository(db, local, api)
        db.ticketDao().upsert(remote.toEntity())
        db.commentDao().insert(CommentEntityForTest.comment(remote.id))

        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), repository.delete(requester, remote.id))
        api.deleteFailure = IOException("server off")
        assertEquals(AppResult.Failure(AppError.SERVICE_UNAVAILABLE), repository.delete(admin, remote.id))
        assertEquals(remote.id, repository.observeTicket(remote.id).first()?.id)

        api.deleteFailure = httpError(404)
        assertEquals(AppResult.Success(Unit), repository.delete(admin, remote.id))
        assertEquals(null, repository.observeTicket(remote.id).first())
        assertEquals(emptyList<Comment>(), db.commentDao().observeForTicket(remote.id).first().map { it.toModel() })
        assertEquals(2, api.deleteCalls)

        val deletable = ticket("PS-delete-success")
        api.details[deletable.id] = TicketDetail(deletable, emptyList())
        db.ticketDao().upsert(deletable.toEntity())
        assertEquals(AppResult.Success(Unit), repository.delete(admin, deletable.id))
        assertEquals(null, repository.observeTicket(deletable.id).first())
        assertEquals(3, api.deleteCalls)
    }

    @Test fun deletingLegacyTicketDoesNotCallRemoteApi() = runBlocking {
        val db = FakeLocalDatabase()
        val local = RoomTicketRepository(db)
        val api = FakeTicketApi()
        val repository = NetworkTicketRepository(db, local, api)
        db.ticketDao().upsert(ticket("PNL-0001").toEntity())

        assertEquals(AppResult.Success(Unit), repository.delete(admin, "PNL-0001"))
        assertEquals(0, api.deleteCalls)
        assertFalse(repository.observeTickets(admin).first().any { it.id == "PNL-0001" })
    }

    private fun otherOperatorId() = DemoAccounts.users.first { it.role == Role.OPERATOR && it.id != operator.id }.id
    private fun otherOperator() = DemoAccounts.users.first { it.id == otherOperatorId() }

    private fun ticket(id: String) = Ticket(
        id, "Falla de caja", "La caja dejó de responder.", Category.STORE, Priority.HIGH,
        TicketStatus.NEW, "Sucursal Maipú", requester.email, requester.name, null, null, 1_000L, 1_000L
    )

    private fun history(ticketId: String) = HistoryEntry(1, ticketId, requester.name, HistoryType.CREATED, "", null, 1_000L)

    private class FakeTicketApi : TicketApi {
        val details = linkedMapOf<String, TicketDetail>()
        val getFailures = mutableMapOf<String, Exception>()
        val createRequestIds = mutableListOf<String>()
        var listFailure: Exception? = null
        var createFailure: Exception? = null
        var loseCreateResponse = false
        var failNextCreate = false
        var deleteFailure: Exception? = null
        var lastAuth: String? = null
        var listCalls = 0
        var getCalls = 0
        var statusCalls = 0
        var assignCalls = 0
        var deleteCalls = 0

        override suspend fun list(auth: String): List<Ticket> {
            lastAuth = auth
            listCalls++
            listFailure?.let { throw it }
            return details.values.map { it.ticket }
        }

        override suspend fun get(auth: String, id: String): TicketDetail {
            lastAuth = auth
            getCalls++
            getFailures[id]?.let { throw it }
            return details[id] ?: throw httpError(404)
        }

        override suspend fun create(auth: String, draft: CreateTicketRequest): TicketDetail {
            lastAuth = auth
            createRequestIds += draft.requestId
            createFailure?.let { throw it }
            if (failNextCreate) {
                failNextCreate = false
                throw IOException("temporarily offline")
            }
            val id = "PS-${draft.requestId}"
            val ticket = Ticket(id, draft.title, draft.description, draft.category, draft.priority, TicketStatus.NEW,
                draft.branch, "solicitante@panalbit.test", "Sofía", null, null, 2_000L, 2_000L)
            val detail = TicketDetail(ticket, listOf(HistoryEntry(0, id, "Sofía", HistoryType.CREATED, "", null, 2_000L)))
            details[id] = detail
            if (loseCreateResponse) {
                loseCreateResponse = false
                throw IOException("Response lost after commit")
            }
            return detail
        }

        override suspend fun status(auth: String, id: String, change: StatusRequest): TicketDetail {
            lastAuth = auth
            statusCalls++
            val old = details[id] ?: throw httpError(404)
            val updated = old.copy(ticket = old.ticket.copy(status = change.status, updatedAt = 3_000L))
            details[id] = updated
            return updated
        }

        override suspend fun assign(auth: String, id: String, assignment: AssignmentRequest): TicketDetail {
            lastAuth = auth
            assignCalls++
            val old = details[id] ?: throw httpError(404)
            val assignee = DemoAccounts.users.first { it.id == assignment.assigneeId }
            val updated = old.copy(ticket = old.ticket.copy(status = TicketStatus.ASSIGNED, assigneeEmail = assignee.email, assigneeName = assignee.name))
            details[id] = updated
            return updated
        }

        override suspend fun delete(auth: String, id: String) {
            lastAuth = auth
            deleteCalls++
            deleteFailure?.let { throw it }
            details.remove(id) ?: throw httpError(404)
        }
    }

    private object CommentEntityForTest {
        fun comment(ticketId: String) = com.example.evaluacion1.repository.local.CommentEntity(
            ticketId = ticketId, authorName = "Sofía", authorEmail = "solicitante@panalbit.test", text = "Dato", createdAt = 1L
        )
    }
}

private fun httpError(code: Int) = HttpException(Response.error<Unit>(code, ResponseBody.create(null, "")))
