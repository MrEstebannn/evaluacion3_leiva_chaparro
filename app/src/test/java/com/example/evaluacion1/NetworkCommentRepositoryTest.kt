package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.repository.remote.CommentApi
import com.example.evaluacion1.repository.remote.CreateCommentRequest
import com.example.evaluacion1.viewmodel.DetailMessage
import com.example.evaluacion1.viewmodel.TicketDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import okhttp3.Credentials
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkCommentRepositoryTest {
    private val dispatcher = StandardTestDispatcher()
    private val requester = DemoAccounts.users.first { it.role == Role.REQUESTER }
    private val operator = DemoAccounts.users.first { it.role == Role.OPERATOR }
    private val ticket = Ticket(
        id = "PS-remote-ticket-123",
        title = "Falla en terminal",
        description = "El terminal no procesa pagos.",
        category = Category.STORE,
        priority = Priority.HIGH,
        status = TicketStatus.NEW,
        branch = "Sucursal Maipú",
        requesterEmail = requester.email,
        requesterName = requester.name,
        assigneeEmail = null,
        assigneeName = null,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )
    private val tickets = FakeTickets(ticket)
    private val api = FakeCommentApi()
    private val local = FakeLocalComments()
    private val comments = NetworkCommentRepository(local, tickets, api, pollIntervalMillis = 5_000)

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun commentPostedByRequesterCanBeReadByAnotherAuthorizedAccount() = runTest(dispatcher) {
        assertTrue(comments.addComment(requester, ticket.id, "Revisión agendada") is AppResult.Success)
        assertEquals(Credentials.basic(requester.email, DemoAccounts.DEMO_PASSWORD), api.lastAuthorization)

        val otherInstallationComments = comments.observeComments(operator, ticket.id).first()

        assertEquals("Revisión agendada", otherInstallationComments.single().text)
        assertEquals(operator.email, api.lastAuthorizationEmail)
        assertEquals(ticket.id, api.lastTicketId)
    }

    @Test fun failedPostKeepsTextAndCanBeRetried() = runTest(dispatcher) {
        val syncedTickets = FakeSyncedTickets(tickets)
        val viewModel = TicketDetailViewModel(syncedTickets, comments, requester, ticket.id)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect() }
        runCurrent()

        api.offline = true
        viewModel.onCommentChange("Comentario para reintentar")
        viewModel.sendComment()
        runCurrent()

        assertEquals("Comentario para reintentar", viewModel.state.value.form.commentText)
        assertEquals(DetailMessage.SERVICE_UNAVAILABLE, viewModel.state.value.form.message)

        api.offline = false
        viewModel.sendComment()
        runCurrent()

        assertEquals("", viewModel.state.value.form.commentText)
        assertEquals(DetailMessage.COMMENT_ADDED, viewModel.state.value.form.message)
        assertEquals(listOf("Comentario para reintentar", "Comentario para reintentar"), api.postedTexts)
    }

    @Test fun legacyPnlCommentsStayInRoomRepository() = runTest(dispatcher) {
        val legacyComment = Comment(1, "PNL-0001", requester.name, requester.email, "Dato local", 500L)
        local.comments = listOf(legacyComment)

        val observed = comments.observeComments(requester, "PNL-0001").first()

        assertEquals(listOf(legacyComment), observed)
        assertEquals(1, local.observeCalls)
        assertEquals(0, api.listCalls)
    }

    private class FakeCommentApi : CommentApi {
        var offline = false
        var lastAuthorization: String? = null
        var lastAuthorizationEmail: String? = null
        var lastTicketId: String? = null
        var listCalls = 0
        val postedTexts = mutableListOf<String>()
        private val comments = mutableListOf<Comment>()

        override suspend fun list(auth: String, ticketId: String): List<Comment> {
            checkOnline()
            listCalls++
            record(auth, ticketId)
            return comments.toList()
        }

        override suspend fun create(auth: String, ticketId: String, request: CreateCommentRequest): Comment {
            postedTexts += request.text
            checkOnline()
            record(auth, ticketId)
            val email = lastAuthorizationEmail.orEmpty()
            val comment = Comment(comments.size + 1L, ticketId, "Solicitante", email, request.text, 2_000L)
            comments += comment
            return comment
        }

        override suspend fun deleteAll(auth: String, ticketId: String) {
            checkOnline()
            record(auth, ticketId)
            comments.removeAll { it.ticketId == ticketId }
        }

        private fun record(auth: String, ticketId: String) {
            lastAuthorization = auth
            lastTicketId = ticketId
            lastAuthorizationEmail = when (auth) {
                Credentials.basic(DemoAccounts.users.first { it.role == Role.REQUESTER }.email, DemoAccounts.DEMO_PASSWORD) ->
                    DemoAccounts.users.first { it.role == Role.REQUESTER }.email
                Credentials.basic(DemoAccounts.users.first { it.role == Role.OPERATOR }.email, DemoAccounts.DEMO_PASSWORD) ->
                    DemoAccounts.users.first { it.role == Role.OPERATOR }.email
                else -> null
            }
        }

        private fun checkOnline() {
            if (offline) throw IOException("comments service unavailable")
        }
    }

    private class FakeLocalComments : CommentRepository {
        var comments: List<Comment> = emptyList()
        var observeCalls = 0

        override fun observeComments(actor: User, ticketId: String): Flow<List<Comment>> {
            observeCalls++
            return flowOf(comments.filter { it.ticketId == ticketId })
        }

        override suspend fun addComment(actor: User, ticketId: String, text: String) = AppResult.Success(Unit)
    }

    private class FakeTickets(private val ticket: Ticket) : TicketRepository {
        override fun observeTickets(user: User): Flow<List<Ticket>> = flowOf(listOf(ticket))
        override fun observeTicket(ticketId: String): Flow<Ticket?> = flowOf(ticket.takeIf { it.id == ticketId })
        override fun observeHistory(ticketId: String): Flow<List<HistoryEntry>> = flowOf(emptyList())
        override suspend fun createTicket(actor: User, draft: NewTicketDraft): AppResult<String> =
            AppResult.Failure(AppError.INVALID_INPUT)
        override suspend fun changeStatus(actor: User, ticketId: String, newStatus: TicketStatus, note: String): AppResult<Unit> =
            AppResult.Failure(AppError.INVALID_INPUT)
        override suspend fun assignTicket(actor: User, ticketId: String, assigneeId: Long): AppResult<Unit> =
            AppResult.Failure(AppError.INVALID_INPUT)
    }

    private class FakeSyncedTickets(private val delegate: TicketRepository) : SyncedTickets, TicketRepository by delegate {
        override suspend fun refresh(actor: User): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun refreshDetail(actor: User, id: String): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun delete(actor: User, id: String): AppResult<Unit> = AppResult.Success(Unit)
    }
}
