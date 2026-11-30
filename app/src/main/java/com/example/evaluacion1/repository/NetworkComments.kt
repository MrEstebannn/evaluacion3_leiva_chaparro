package com.example.evaluacion1.repository

import com.example.evaluacion1.model.Comment
import com.example.evaluacion1.model.User
import com.example.evaluacion1.repository.remote.CommentApi
import com.example.evaluacion1.repository.remote.CommentRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Credentials

class NetworkComments(private val local: CommentRepository, private val api: CommentApi) : CommentRepository {
    private val remote = MutableStateFlow<Map<String, List<Comment>>>(emptyMap())
    private val lock = Mutex()

    override fun observeComments(ticketId: String) = combine(local.observeComments(ticketId), remote) { saved, received ->
        // Keep comments from installations predating the remote service.
        (saved + received[ticketId].orEmpty().map { it.copy(id = -it.id) }).sortedBy { it.createdAt }
    }

    override suspend fun refresh(actor: User, ticketId: String): AppResult<Unit> = lock.withLock {
        if (!ticketId.startsWith("PS-")) return@withLock AppResult.Success(Unit)
        serviceCall {
            val items = api.list(Credentials.basic(actor.email, DemoAccounts.DEMO_PASSWORD), ticketId)
            remote.value = remote.value + (ticketId to items)
        }
    }

    override suspend fun addComment(actor: User, ticketId: String, text: String): AppResult<Unit> = lock.withLock {
        if (!ticketId.startsWith("PS-")) return@withLock local.addComment(actor, ticketId, text)
        serviceCall {
            val item = api.add(Credentials.basic(actor.email, DemoAccounts.DEMO_PASSWORD), ticketId, CommentRequest(text.trim()))
            remote.value = remote.value + (ticketId to (remote.value[ticketId].orEmpty() + item))
        }
    }
}
