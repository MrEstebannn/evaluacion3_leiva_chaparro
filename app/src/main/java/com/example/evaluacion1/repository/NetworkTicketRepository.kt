package com.example.evaluacion1.repository

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.local.TicketEntity
import com.example.evaluacion1.repository.local.LocalDatabase
import com.example.evaluacion1.repository.local.toEntity
import com.example.evaluacion1.repository.remote.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Credentials
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

internal suspend fun <T> serviceCall(action: suspend () -> T): AppResult<T> = try {
    AppResult.Success(action())
} catch (e: IOException) {
    AppResult.Failure(AppError.SERVICE_UNAVAILABLE)
} catch (e: HttpException) {
    val error = when (e.code()) {
        400 -> AppError.INVALID_INPUT
        401, 403 -> AppError.PERMISSION_DENIED
        404 -> AppError.NOT_FOUND
        409 -> AppError.INVALID_TRANSITION
        else -> AppError.SERVICE_UNAVAILABLE
    }
    AppResult.Failure(error)
}

interface SyncedTickets : TicketRepository {
    suspend fun refresh(actor: User): AppResult<Unit>
    suspend fun refreshDetail(actor: User, id: String): AppResult<Unit>
    suspend fun delete(actor: User, id: String): AppResult<Unit>
}

class NetworkTicketRepository(
    private val db: LocalDatabase,
    private val local: TicketRepository,
    private val api: TicketApi,
    private val enqueueUpload: (String) -> Unit = {}
) : SyncedTickets, TicketRepository by local {
    // Serialize snapshots and writes so an older list cannot overwrite a confirmed change.
    private val sync = Mutex()
    private val ticketDao = db.ticketDao()
    private val historyDao = db.historyDao()

    private fun auth(actor: User) = Credentials.basic(actor.email, DemoAccounts.DEMO_PASSWORD)

    override suspend fun refresh(actor: User): AppResult<Unit> = sync.withLock {
        val snapshot = serviceCall {
            val remote = api.list(auth(actor))
            val ids = remote.mapTo(mutableSetOf()) { it.id }
            db.transaction {
                for (old in local.observeTickets(actor).first()) {
                    if (old.localDelivery == null && old.id.startsWith("PS-") && old.id !in ids) evict(old.id)
                }
                ticketDao.upsertAll(remote.map { it.toEntity() })
            }
        }
        if (snapshot is AppResult.Failure) return@withLock snapshot
        for (row in ticketDao.pendingCreates().filter { it.requesterEmail == actor.email }) {
            val result = upload(row)
            if (result == AppResult.Failure(AppError.SERVICE_UNAVAILABLE)) return@withLock result
        }
        AppResult.Success(Unit)
    }

    override suspend fun refreshDetail(actor: User, id: String): AppResult<Unit> = sync.withLock {
        if (!id.startsWith("PS-") || ticketDao.getById(id)?.localDelivery != null) return@withLock AppResult.Success(Unit)
        val result = serviceCall { save(api.get(auth(actor), id)) }
        if (result == AppResult.Failure(AppError.NOT_FOUND)) db.transaction { evict(id) }
        result
    }

    override suspend fun createTicket(actor: User, draft: NewTicketDraft) = sync.withLock {
        if (!actor.active || !Permissions.has(actor.role, Capability.CREATE_TICKET)) {
            return@withLock AppResult.Failure(AppError.PERMISSION_DENIED)
        }
        if (draft.title.trim().length !in 5..80 || draft.description.trim().length !in 10..500 ||
            draft.branch.trim().length !in 1..120) return@withLock AppResult.Failure(AppError.INVALID_INPUT)

        val id = "PS-" + UUID.randomUUID()
        val now = System.currentTimeMillis()
        val row = TicketEntity(id, draft.title.trim(), draft.description.trim(), draft.category, draft.priority,
            TicketStatus.NEW, draft.branch.trim(), actor.email, actor.name, null, null, now, now, LocalDelivery.PENDING)
        ticketDao.upsert(row)
        enqueueUpload(id)
        when (val result = upload(row)) {
            is AppResult.Success -> AppResult.Success(id)
            is AppResult.Failure -> if (result.error == AppError.SERVICE_UNAVAILABLE) AppResult.Success(id) else {
                ticketDao.remove(id)
                result
            }
        }
    }

    suspend fun retryCreate(id: String): AppResult<Unit> = sync.withLock {
        val row = ticketDao.getById(id)
        if (row?.localDelivery != LocalDelivery.PENDING) return@withLock AppResult.Success(Unit)
        upload(row)
    }

    suspend fun schedulePendingCreates() {
        ticketDao.pendingCreates().forEach { enqueueUpload(it.id) }
    }

    private suspend fun upload(row: TicketEntity): AppResult<Unit> {
        val request = CreateTicketRequest(row.id.removePrefix("PS-"), row.title, row.description,
            row.category, row.priority, row.branch)
        val credentials = Credentials.basic(row.requesterEmail, DemoAccounts.DEMO_PASSWORD)
        val result = serviceCall { save(api.create(credentials, request)) }
        if (result is AppResult.Failure && result.error != AppError.SERVICE_UNAVAILABLE) {
            ticketDao.upsert(row.copy(localDelivery = LocalDelivery.REJECTED))
        }
        return result
    }

    override suspend fun changeStatus(actor: User, ticketId: String, newStatus: TicketStatus, note: String) = sync.withLock {
        if (!ticketId.startsWith("PS-")) return@withLock local.changeStatus(actor, ticketId, newStatus, note)
        serviceCall { save(api.status(auth(actor), ticketId, StatusRequest(newStatus, note))) }
    }

    override suspend fun assignTicket(actor: User, ticketId: String, assigneeId: Long) = sync.withLock {
        if (!ticketId.startsWith("PS-")) return@withLock local.assignTicket(actor, ticketId, assigneeId)
        serviceCall { save(api.assign(auth(actor), ticketId, AssignmentRequest(assigneeId))) }
    }

    override suspend fun delete(actor: User, id: String): AppResult<Unit> = sync.withLock {
        if (actor.role != Role.ADMIN) return@withLock AppResult.Failure(AppError.PERMISSION_DENIED)
        if (id.startsWith("PS-")) {
            val result = serviceCall { api.delete(auth(actor), id) }
            if (result is AppResult.Failure && result.error != AppError.NOT_FOUND) return@withLock result
        }
        db.transaction {
            evict(id)
            db.commentDao().remove(id)
        }
        AppResult.Success(Unit)
    }

    private suspend fun save(detail: TicketDetail) = db.transaction {
        ticketDao.upsert(detail.ticket.toEntity())
        historyDao.remove(detail.ticket.id)
        // Room owns its row IDs, including history created before the remote service existed.
        historyDao.insertAll(detail.history.asReversed().map { it.toEntity().copy(id = 0) })
    }

    private suspend fun evict(id: String) {
        historyDao.remove(id)
        ticketDao.remove(id)
    }
}
