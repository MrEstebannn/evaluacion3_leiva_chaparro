package com.example.evaluacion1

import com.example.evaluacion1.repository.HolidayRepository
import com.example.evaluacion1.repository.NetworkHolidayRepository
import com.example.evaluacion1.repository.remote.HolidayApi
import com.example.evaluacion1.repository.remote.PublicHolidayDto
import com.example.evaluacion1.repository.remote.CommentApi
import com.example.evaluacion1.repository.remote.TicketApi
import com.example.evaluacion1.viewmodel.HolidayViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HolidayViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun externalRepositoryRequestsChileForTheRequestedYear() = runTest(dispatcher) {
        val api = FakeHolidayApi()
        val result = NetworkHolidayRepository(api).getChileHolidays(2026)

        assertEquals(2026, api.requestedYear)
        assertEquals("CL", api.requestedCountry)
        assertEquals(api.holidays, result)
    }

    @Test fun retrofitClientsCanBeConstructed() {
        assertNotNull(HolidayApi.create())
        assertNotNull(TicketApi.create())
        assertNotNull(CommentApi.create())
    }

    @Test fun viewModelSortsResultsAndRetriesAfterFailure() = runTest(dispatcher) {
        val repo = FakeHolidayRepository().apply { fail = true }
        val viewModel = HolidayViewModel(repo)
        assertTrue(viewModel.state.value.isLoading)
        runCurrent()
        assertFalse(viewModel.state.value.isLoading)
        assertNotNull(viewModel.state.value.errorMessage)

        repo.fail = false
        repo.holidays = listOf(sampleHoliday("2026-09-18"), sampleHoliday("2026-01-01"))
        viewModel.loadHolidays()
        runCurrent()

        assertNull(viewModel.state.value.errorMessage)
        assertEquals(listOf("2026-01-01", "2026-09-18"), viewModel.state.value.holidays.map { it.date })
        assertEquals(2, repo.calls)
    }

    @Test fun duplicateLoadsAreIgnoredUntilTheActiveRequestFinishes() = runTest(dispatcher) {
        val gate = CompletableDeferred<List<PublicHolidayDto>>()
        val repo = object : HolidayRepository {
            var calls = 0
            override suspend fun getChileHolidays(year: Int): List<PublicHolidayDto> {
                calls++
                return gate.await()
            }
        }
        val viewModel = HolidayViewModel(repo)
        runCurrent()
        viewModel.loadHolidays()
        runCurrent()
        assertEquals(1, repo.calls)
        assertTrue(viewModel.state.value.isLoading)

        gate.complete(listOf(sampleHoliday("2026-05-21")))
        runCurrent()
        assertFalse(viewModel.state.value.isLoading)
        assertEquals("2026-05-21", viewModel.state.value.holidays.single().date)
    }

    private class FakeHolidayRepository : HolidayRepository {
        var fail = false
        var calls = 0
        var holidays = listOf(sampleHoliday("2026-01-01"))
        override suspend fun getChileHolidays(year: Int): List<PublicHolidayDto> {
            calls++
            if (fail) throw IOException("sin conexión")
            return holidays
        }
    }

    private class FakeHolidayApi : HolidayApi {
        var requestedYear: Int? = null
        var requestedCountry: String? = null
        val holidays = listOf(sampleHoliday("2026-01-01"))
        override suspend fun publicHolidays(year: Int, countryCode: String): List<PublicHolidayDto> {
            requestedYear = year
            requestedCountry = countryCode
            return holidays
        }
    }
}

private fun sampleHoliday(date: String) = PublicHolidayDto(date, "Festividad", "Holiday", true, true)
