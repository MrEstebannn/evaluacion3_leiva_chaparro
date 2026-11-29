package com.example.evaluacion1

import com.example.evaluacion1.repository.AppError
import com.example.evaluacion1.repository.AppResult
import com.example.evaluacion1.repository.serviceCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class TicketServiceCallTest {
    @Test fun connectionFailureCanBeRetried() = runBlocking {
        assertEquals(AppResult.Failure(AppError.SERVICE_UNAVAILABLE), serviceCall { throw IOException() })
        assertEquals(AppResult.Success("PS-demo"), serviceCall { "PS-demo" })
    }

    @Test fun serverFailuresPreserveTheirMeaning() = runBlocking {
        val cases = mapOf(400 to AppError.INVALID_INPUT, 401 to AppError.PERMISSION_DENIED,
            403 to AppError.PERMISSION_DENIED, 404 to AppError.NOT_FOUND,
            409 to AppError.INVALID_TRANSITION, 503 to AppError.SERVICE_UNAVAILABLE)
        for ((code, expected) in cases) {
            val error = HttpException(Response.error<Unit>(code, ResponseBody.create(null, "")))
            assertEquals(AppResult.Failure(expected), serviceCall { throw error })
        }
    }

    @Test(expected = CancellationException::class)
    fun cancellingScreenDoesNotReportNetworkFailure() {
        runBlocking { serviceCall<Unit> { throw CancellationException() } }
    }
}
