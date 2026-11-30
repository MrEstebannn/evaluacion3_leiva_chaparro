package com.example.evaluacion1.ui.tickets

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.evaluacion1.repository.AppResult
import com.example.evaluacion1.repository.serviceCall
import com.example.evaluacion1.repository.remote.Holiday
import com.example.evaluacion1.repository.remote.HolidayApi
import java.util.Calendar

@Composable
fun HolidayDialog(onClose: () -> Unit) {
    val year = Calendar.getInstance().get(Calendar.YEAR)
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<AppResult<List<Holiday>>?>(null) }
    LaunchedEffect(year, attempt) {
        result = null
        result = serviceCall { HolidayApi.instance.forYear(year) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Feriados de Chile · $year") },
        text = {
            when (val data = result) {
                null -> CircularProgressIndicator()
                is AppResult.Failure -> Text("No se pudo cargar el calendario.")
                is AppResult.Success -> if (data.data.isEmpty()) Text("Sin feriados registrados.")
                    else LazyColumn { items(data.data) { Text("${it.date} · ${it.localName}") } }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = {
            if (result is AppResult.Failure) TextButton(onClick = { attempt++ }) { Text("Reintentar") }
        }
    )
}
