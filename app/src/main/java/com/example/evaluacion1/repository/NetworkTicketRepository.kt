package com.example.evaluacion1.repository

import androidx.room.withTransaction
import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.local.AppDatabase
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
    private val db: AppDatabase,
    private val local: TicketRepository,
    private val api: TicketApi
) : SyncedTickets, TicketRepository by local {
    // Serialize snapshots and writes so an older list cannot overwrite a confirmed change.
    private val sync = Mutex()
    private val ticketDao = db.ticketDao()
    private val historyDao = db.historyDao()
    private var pendingCreate: Pair<Pair<String, NewTicketDraft>, String>? = null

    private fun auth(actor: User) = Credentials.basic(actor.email, DemoAccounts.DEMO_PASSWORD)

    override suspend fun refresh(actor: User) = sync.withLock {
        serviceCall {
            val remote = api.list(auth(actor))
            val ids = remote.mapTo(mutableSetOf()) { it.id }
            db.withTransaction {
                for (old in local.observeTickets(actor).first()) {
                    if (old.id.startsWith("PS-") && old.id !in ids) evict(old.id)
                }
                ticketDao.upsertAll(remote.map { it.toEntity() })
            }
        }
    }

    override suspend fun refreshDetail(actor: User, id: String): AppResult<Unit> = sync.withLock {
        if (!id.startsWith("PS-")) return@withLock AppResult.Success(Unit)
        val result = serviceCall { save(api.get(auth(actor), id)) }
        if (result == AppResult.Failure(AppError.NOT_FOUND)) db.withTransaction { evict(id) }
        result
    }

    override suspend fun createTicket(actor: User, draft: NewTicketDraft) = sync.withLock {
        val key = actor.email to draft
        val requestId = pendingCreate?.takeIf { it.first == key }?.second ?: UUID.randomUUID().toString()
        pendingCreate = key to requestId
        serviceCall {
            val request = CreateTicketRequest(requestId, draft.title, draft.description, draft.category, draft.priority, draft.branch)
            val detail = api.create(auth(actor), request)
            save(detail)
            pendingCreate = null
            detail.ticket.id
        }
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
        db.withTransaction {
            evict(id)
            db.commentDao().remove(id)
        }
        AppResult.Success(Unit)
    }

    private suspend fun save(detail: TicketDetail) = db.withTransaction {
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
