package com.example.evaluacion1.repository.remote

import com.example.evaluacion1.BuildConfig
import com.example.evaluacion1.model.Category
import com.example.evaluacion1.model.HistoryEntry
import com.example.evaluacion1.model.Priority
import com.example.evaluacion1.model.Ticket
import com.example.evaluacion1.model.TicketStatus
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class CreateTicketRequest(val requestId: String, val title: String, val description: String,
                               val category: Category, val priority: Priority, val branch: String)
data class StatusRequest(val status: TicketStatus, val note: String)
data class AssignmentRequest(val assigneeId: Long)
data class TicketDetail(val ticket: Ticket, val history: List<HistoryEntry>)

interface TicketApi {
    @GET("api/tickets")
    suspend fun list(@Header("Authorization") auth: String): List<Ticket>

    @GET("api/tickets/{id}")
    suspend fun get(@Header("Authorization") auth: String, @Path("id") id: String): TicketDetail

    @POST("api/tickets")
    suspend fun create(@Header("Authorization") auth: String, @Body draft: CreateTicketRequest): TicketDetail

    @PUT("api/tickets/{id}/status")
    suspend fun status(@Header("Authorization") auth: String, @Path("id") id: String, @Body change: StatusRequest): TicketDetail

    @PUT("api/tickets/{id}/assignee")
    suspend fun assign(@Header("Authorization") auth: String, @Path("id") id: String, @Body assignment: AssignmentRequest): TicketDetail

    @DELETE("api/tickets/{id}")
    suspend fun delete(@Header("Authorization") auth: String, @Path("id") id: String)

    companion object {
        fun create(): TicketApi = Retrofit.Builder().baseUrl(BuildConfig.TICKETS_URL)
            .addConverterFactory(GsonConverterFactory.create()).build().create(TicketApi::class.java)
    }
}
