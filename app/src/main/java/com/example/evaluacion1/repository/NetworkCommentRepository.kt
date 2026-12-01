package com.example.evaluacion1.repository

import com.example.evaluacion1.model.Comment
import com.example.evaluacion1.model.User
import com.example.evaluacion1.repository.remote.CommentApi
import com.example.evaluacion1.repository.remote.CreateCommentRequest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import okhttp3.Credentials

/** Uses the comments service for remote PS tickets and keeps legacy PNL comments in Room. */
class NetworkCommentRepository(
    private val local: CommentRepository,
    private val tickets: TicketRepository,
    private val api: CommentApi,
    private val pollIntervalMillis: Long = COMMENTS_POLL_INTERVAL_MS
) : CommentRepository {

    override fun observeComments(actor: User, ticketId: String): Flow<List<Comment>> {
        if (!ticketId.startsWith(REMOTE_TICKET_PREFIX)) {
            return local.observeComments(actor, ticketId)
        }

        return flow {
            emit(emptyList())
            while (currentCoroutineContext().isActive) {
                if (tickets.observeTicket(ticketId).first()?.localDelivery != null) {
                    delay(pollIntervalMillis)
                    continue
                }
                when (val result = serviceCall { api.list(auth(actor), ticketId) }) {
                    is AppResult.Success -> emit(result.data)
                    is AppResult.Failure -> Unit // Keep the last visible list; the composer reports send failures.
                }
                delay(pollIntervalMillis)
            }
        }.distinctUntilChanged()
    }

    override suspend fun addComment(actor: User, ticketId: String, text: String): AppResult<Unit> {
        if (!ticketId.startsWith(REMOTE_TICKET_PREFIX)) {
            return local.addComment(actor, ticketId, text)
        }

        val ticket = tickets.observeTicket(ticketId).first()
            ?: return AppResult.Failure(AppError.NOT_FOUND)
        if (!Permissions.canComment(actor, ticket)) {
            return AppResult.Failure(AppError.PERMISSION_DENIED)
        }
        val trimmed = text.trim()
        if (trimmed.length !in COMMENT_MIN..COMMENT_MAX) {
            return AppResult.Failure(AppError.INVALID_INPUT)
        }

        return when (val result = serviceCall {
            api.create(auth(actor), ticketId, CreateCommentRequest(trimmed))
        }) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> result
        }
    }

    private fun auth(actor: User): String = Credentials.basic(actor.email, DemoAccounts.DEMO_PASSWORD)

    private companion object {
        const val REMOTE_TICKET_PREFIX = "PS-"
        const val COMMENT_MIN = 3
        const val COMMENT_MAX = 500
        const val COMMENTS_POLL_INTERVAL_MS = 2_000L
    }
}
