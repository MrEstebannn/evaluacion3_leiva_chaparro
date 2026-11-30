package com.example.evaluacion1.repository

import com.example.evaluacion1.repository.remote.HolidayApi
import com.example.evaluacion1.repository.remote.PublicHolidayDto

interface HolidayRepository {
    suspend fun getChileHolidays(year: Int): List<PublicHolidayDto>
}

class NetworkHolidayRepository(
    private val api: HolidayApi = HolidayApi.create()
) : HolidayRepository {
    override suspend fun getChileHolidays(year: Int): List<PublicHolidayDto> =
        api.publicHolidays(year = year, countryCode = CHILE_COUNTRY_CODE)

    private companion object {
        const val CHILE_COUNTRY_CODE = "CL"
    }
}
