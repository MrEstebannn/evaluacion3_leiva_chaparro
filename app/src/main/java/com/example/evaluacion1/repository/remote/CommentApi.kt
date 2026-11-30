package com.example.evaluacion1.repository.remote

import com.example.evaluacion1.BuildConfig
import com.example.evaluacion1.model.Comment
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class CommentRequest(val text: String)

interface CommentApi {
    @GET("api/tickets/{id}/comments")
    suspend fun list(@Header("Authorization") auth: String, @Path("id") id: String): List<Comment>

    @POST("api/tickets/{id}/comments")
    suspend fun add(@Header("Authorization") auth: String, @Path("id") id: String, @Body body: CommentRequest): Comment

    companion object {
        fun create(): CommentApi = Retrofit.Builder().baseUrl(BuildConfig.COMMENTS_URL)
            .addConverterFactory(GsonConverterFactory.create()).build().create(CommentApi::class.java)
    }
}
