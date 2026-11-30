package com.example.evaluacion1.repository.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path

data class Holiday(val date: String, val localName: String)

interface HolidayApi {
    @GET("api/v3/PublicHolidays/{year}/CL")
    suspend fun forYear(@Path("year") year: Int): List<Holiday>

    companion object {
        val instance: HolidayApi by lazy {
            Retrofit.Builder().baseUrl("https://date.nager.at/")
                .addConverterFactory(GsonConverterFactory.create()).build().create(HolidayApi::class.java)
        }
    }
}
