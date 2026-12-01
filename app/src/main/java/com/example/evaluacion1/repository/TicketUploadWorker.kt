package com.example.evaluacion1.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

class TicketUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(TICKET_ID) ?: return Result.failure()
        return when (val result = RepositoryProvider.tickets.retryCreate(id)) {
            is AppResult.Success -> Result.success()
            is AppResult.Failure -> if (result.error == AppError.SERVICE_UNAVAILABLE) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TICKET_ID = "ticketId"

        fun enqueue(context: Context, id: String) {
            // USB forwarding can reach Spring Boot even when Android has no internet connection.
            val work = OneTimeWorkRequestBuilder<TicketUploadWorker>()
                .setInputData(workDataOf(TICKET_ID to id))
                .setInitialDelay(10, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("upload-$id", ExistingWorkPolicy.KEEP, work)
        }
    }
}
