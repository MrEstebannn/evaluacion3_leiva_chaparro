package com.example.evaluacion1

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.app.Application
import com.example.evaluacion1.repository.RepositoryProvider

class Evaluacion1App : Application() {
    override fun onCreate() {
        super.onCreate()
        RepositoryProvider.init(this)
        CoroutineScope(Dispatchers.IO).launch { RepositoryProvider.tickets.schedulePendingCreates() }
    }
}