package com.example.evaluacion1

import com.example.evaluacion1.model.User
import com.example.evaluacion1.repository.*
import com.example.evaluacion1.viewmodel.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelsTest {
    private val dispatcher = StandardTestDispatcher()
    private val user = DemoAccounts.users.first()

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun loginValidatesInputsClearsErrorsAndCompletesSuccess() = runTest(dispatcher) {
        val auth = FakeAuth(user)
        val viewModel = LoginViewModel(auth)
        viewModel.submit()
        assertEquals(FieldError.Required, viewModel.state.value.emailError)
        assertEquals(FieldError.Required, viewModel.state.value.passwordError)

        viewModel.fillDemoAccount(user.email)
        assertEquals(DemoAccounts.DEMO_PASSWORD, viewModel.state.value.password)
        viewModel.onEmailChange("correo-no-valido")
        viewModel.onPasswordChange("clave")
        viewModel.submit()
        assertEquals(FieldError.InvalidEmail, viewModel.state.value.emailError)

        viewModel.fillDemoAccount(user.email)
        viewModel.submit()
        assertTrue(viewModel.state.value.isLoading)
        runCurrent()
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(user, viewModel.state.value.loggedInUser)
        assertNull(viewModel.state.value.loginError)
        viewModel.onLoginHandled()
        assertEquals(LoginUiState(), viewModel.state.value)
    }

    @Test fun loginFailureCanBeCorrectedAndSubmittedAgain() = runTest(dispatcher) {
        val auth = FakeAuth(user).apply { loginResult = AppResult.Failure(AppError.INVALID_CREDENTIALS) }
        val viewModel = LoginViewModel(auth)
        viewModel.onEmailChange(user.email)
        viewModel.onPasswordChange("incorrecta")
        viewModel.submit()
        runCurrent()
        assertEquals(AppError.INVALID_CREDENTIALS, viewModel.state.value.loginError)

        auth.loginResult = AppResult.Success(user)
        viewModel.onPasswordChange(DemoAccounts.DEMO_PASSWORD)
        assertNull(viewModel.state.value.loginError)
        viewModel.submit()
        runCurrent()
        assertEquals(user, viewModel.state.value.loggedInUser)
    }

    @Test fun secondLoginTapDoesNotStartAnotherRequest() = runTest(dispatcher) {
        val gate = CompletableDeferred<AppResult<User>>()
        val auth = FakeAuth(user).apply { pendingLogin = gate }
        val viewModel = LoginViewModel(auth)
        viewModel.onEmailChange(user.email)
        viewModel.onPasswordChange(DemoAccounts.DEMO_PASSWORD)
        viewModel.submit()
        viewModel.submit()
        runCurrent()
        assertEquals(1, auth.loginCalls)
        gate.complete(AppResult.Success(user))
        runCurrent()
        assertEquals(user, viewModel.state.value.loggedInUser)
    }

    @Test fun sessionRestoresOnlyKnownAccountsAndPersistsLoginAndLogout() = runTest(dispatcher) {
        val auth = FakeAuth(user)
        val store = FakeSessionPersistence(user.email)
        val viewModel = SessionViewModel(auth, store)
        runCurrent()
        assertEquals(SessionState.LoggedIn(user), viewModel.state.value)
        assertEquals(user.email, auth.restoredEmail)

        viewModel.logout()
        runCurrent()
        assertEquals(SessionState.LoggedOut, viewModel.state.value)
        assertTrue(auth.loggedOut)
        assertNull(store.email.value)

        val loggedIn = SessionState.LoggedIn(user)
        viewModel.onLoggedIn(user)
        runCurrent()
        assertEquals(loggedIn, viewModel.state.value)
        assertEquals(user.email, store.email.value)

        val invalidSession = SessionViewModel(auth, FakeSessionPersistence("unknown@example.test"))
        runCurrent()
        assertEquals(SessionState.LoggedOut, invalidSession.state.value)

        val emptySession = SessionViewModel(auth, FakeSessionPersistence(null))
        runCurrent()
        assertEquals(SessionState.LoggedOut, emptySession.state.value)
    }

    private class FakeAuth(private val user: User) : AuthRepository {
        private val current = MutableStateFlow<User?>(null)
        override val currentUser = current
        var loginResult: AppResult<User> = AppResult.Success(user)
        var pendingLogin: CompletableDeferred<AppResult<User>>? = null
        var loginCalls = 0
        var restoredEmail: String? = null
        var loggedOut = false

        override suspend fun login(email: String, password: String): AppResult<User> {
            loginCalls++
            val result = pendingLogin?.await() ?: loginResult
            if (result is AppResult.Success) current.value = result.data
            return result
        }

        override suspend fun restore(email: String): User? {
            restoredEmail = email
            return user.takeIf { it.email == email }
        }

        override fun logout() {
            loggedOut = true
            current.value = null
        }
    }

    private class FakeSessionPersistence(initialEmail: String?) : SessionPersistence {
        val email = MutableStateFlow(initialEmail)
        override val savedEmail: Flow<String?> = email
        override suspend fun save(email: String) { this.email.value = email }
        override suspend fun clear() { email.value = null }
    }
}
