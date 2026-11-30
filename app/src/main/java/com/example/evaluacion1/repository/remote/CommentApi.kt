package com.example.evaluacion1.repository.remote

import com.example.evaluacion1.BuildConfig
import com.example.evaluacion1.model.Comment
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

data class CreateCommentRequest(val text: String)

interface CommentApi {
    @GET("api/tickets/{ticketId}/comments")
    suspend fun list(
        @Header("Authorization") auth: String,
        @Path("ticketId") ticketId: String
    ): List<Comment>

    @POST("api/tickets/{ticketId}/comments")
    suspend fun create(
        @Header("Authorization") auth: String,
        @Path("ticketId") ticketId: String,
        @Body request: CreateCommentRequest
    ): Comment

    @DELETE("api/tickets/{ticketId}/comments")
    suspend fun deleteAll(
        @Header("Authorization") auth: String,
        @Path("ticketId") ticketId: String
    )

    companion object {
        fun create(): CommentApi = Retrofit.Builder()
            .baseUrl(BuildConfig.COMMENTS_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(CommentApi::class.java)
    }
}
