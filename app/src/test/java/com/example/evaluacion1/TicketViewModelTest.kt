package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TicketViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val requester = DemoAccounts.users.first()
    private val operator = DemoAccounts.users.first { it.role == Role.OPERATOR }
    private val supervisor = DemoAccounts.users.first { it.role == Role.SUPERVISOR }
    private val admin = DemoAccounts.users.first { it.role == Role.ADMIN }
    private val local = InMemoryTicketRepository { 100_000L }
    private val comments = InMemoryCommentRepository(local)
    private val synced = object : SyncedTickets, TicketRepository by local {
        var offline = false
        override suspend fun refresh(actor: User) = if (offline) AppResult.Failure(AppError.SERVICE_UNAVAILABLE) else AppResult.Success(Unit)
        override suspend fun refreshDetail(actor: User, id: String) = refresh(actor)
        override suspend fun delete(actor: User, id: String) =
            if (actor.role == Role.ADMIN) AppResult.Success(Unit) else AppResult.Failure(AppError.PERMISSION_DENIED)
    }

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun loginValidatesRejectsAndRestoresTheDemoAccount() = runTest(dispatcher) {
        val auth = InMemoryAuthRepository()
        val vm = LoginViewModel(auth)
        vm.submit()
        assertNotNull(vm.state.value.emailError)
        vm.onEmailChange(requester.email)
        vm.onPasswordChange("incorrecta")
        vm.submit()
        advanceUntilIdle()
        assertEquals(AppError.INVALID_CREDENTIALS, vm.state.value.loginError)
        vm.fillDemoAccount(requester.email)
        vm.submit()
        advanceUntilIdle()
        assertEquals(requester, vm.state.value.loggedInUser)
        vm.onLoginHandled()
        auth.logout()
        assertNull(auth.currentUser.value)
        assertEquals(requester, auth.restore(requester.email))
        assertNull(auth.restore("ausente"))
    }

    @Test fun remoteCommentsPublishReadAndReportOffline() = runTest(dispatcher) {
        val id = "PS-test"
        val item = Comment(1, id, requester.name, requester.email, "Revisión", 123)
        val api = object : com.example.evaluacion1.repository.remote.CommentApi {
            var offline = false
            override suspend fun list(auth: String, id: String): List<Comment> {
                if (offline) throw java.io.IOException()
                return listOf(item)
            }
            override suspend fun add(auth: String, id: String, body: com.example.evaluacion1.repository.remote.CommentRequest): Comment {
                assertEquals(item.text, body.text)
                return item
            }
        }
        val repo = NetworkComments(comments, api)
        assertTrue(repo.addComment(requester, id, " Revisión ") is AppResult.Success)
        assertEquals(item.text, repo.observeComments(id).first().single().text)
        assertTrue(repo.refresh(requester, id) is AppResult.Success)
        assertEquals(1, repo.observeComments(id).first().size)
        api.offline = true
        assertEquals(AppResult.Failure(AppError.SERVICE_UNAVAILABLE), repo.refresh(requester, id))
        assertTrue(repo.refresh(requester, "PNL-0001") is AppResult.Success)
    }

    @Test fun invalidDraftThenSuccessfulSubmission() = runTest(dispatcher) {
        val vm = CreateTicketViewModel(synced, requester)
        vm.submit()
        assertNotNull(vm.state.value.titleError)
        assertNotNull(vm.state.value.descriptionError)
        assertNotNull(vm.state.value.branchError)
        vm.onTitleChange("Terminal sin red")
        vm.onDescriptionChange("La terminal no procesa pagos.")
        vm.onCategoryChange(Category.STORE)
        vm.onPriorityChange(Priority.HIGH)
        vm.onBranchChange("Sucursal Maipú")
        vm.submit()
        vm.submit()
        assertTrue(vm.state.value.isSubmitting)
        runCurrent()
        val id = vm.state.value.createdTicketId!!
        val detail = TicketDetailViewModel(synced, comments, operator, id)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detail.state.collect() }
        runCurrent()
        assertEquals(Priority.HIGH, detail.state.value.ticket?.priority)
        detail.startStatusChange(TicketStatus.ASSIGNED)
        detail.confirmStatusChange()
        runCurrent()
        assertNotNull(detail.state.value.form.noteError)
        detail.onNoteChange("Inicio revisión")
        detail.confirmStatusChange()
        runCurrent()
        assertEquals(TicketStatus.ASSIGNED, detail.state.value.ticket?.status)
        assertEquals(operator.email, detail.state.value.ticket?.assigneeEmail)
        assertEquals(2, detail.state.value.history.size)
        detail.onCommentChange("Visita programada")
        detail.sendComment()
        runCurrent()
        assertEquals("Visita programada", detail.state.value.comments.single().text)
    }

    @Test fun inboxFiltersAndReportsOfflineThenRecovers() = runTest(dispatcher) {
        val vm = TicketListViewModel(synced, supervisor)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
        runCurrent()
        assertTrue(vm.state.value.showSummary)
        assertTrue(vm.state.value.workload.isNotEmpty())
        vm.onFilterChange(TicketStatus.NEW)
        vm.onQueryChange("PNL-0001")
        runCurrent()
        assertEquals("PNL-0001", vm.state.value.tickets.single().id)
        synced.offline = true
        vm.refresh()
        runCurrent()
        assertEquals(AppError.SERVICE_UNAVAILABLE, vm.refreshError.value)
        assertFalse(vm.refreshing.value)
        synced.offline = false
        vm.refresh()
        runCurrent()
        assertNull(vm.refreshError.value)
    }

    @Test fun detailRequiresAdminForDeleteAndReportsFailure() = runTest(dispatcher) {
        for ((user, message) in listOf(requester to DetailMessage.NO_PERMISSION, admin to DetailMessage.DELETED)) {
            val vm = TicketDetailViewModel(synced, comments, user, "PNL-0001")
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
            vm.delete()
            runCurrent()
            assertEquals(message, vm.state.value.form.message)
            vm.consumeMessage()
            runCurrent()
            assertNull(vm.state.value.form.message)
        }
    }
}
