package com.example.evaluacion1.repository.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path

data class PublicHolidayDto(
    val date: String,
    val localName: String,
    val name: String,
    val fixed: Boolean,
    val global: Boolean,
    val types: List<String> = emptyList()
)

interface HolidayApi {
    @GET("PublicHolidays/{year}/{countryCode}")
    suspend fun publicHolidays(
        @Path("year") year: Int,
        @Path("countryCode") countryCode: String
    ): List<PublicHolidayDto>

    companion object {
        fun create(): HolidayApi = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(HolidayApi::class.java)

        private const val BASE_URL = "https://date.nager.at/api/v3/"
    }
}
