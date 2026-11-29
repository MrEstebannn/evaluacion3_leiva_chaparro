package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
