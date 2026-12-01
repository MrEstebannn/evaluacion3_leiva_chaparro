package com.example.evaluacion1.ui.tickets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import com.example.evaluacion1.ui.theme.panalCardColors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.evaluacion1.repository.remote.PublicHolidayDto
import com.example.evaluacion1.viewmodel.HolidayViewModel
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HolidayScreen(
    onBack: () -> Unit,
    viewModel: HolidayViewModel = viewModel(factory = HolidayViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text("Feriados de Chile ${state.year}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::loadHolidays, enabled = !state.isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar feriados")
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading && state.holidays.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Text("Consultando calendario…", modifier = Modifier.padding(top = 12.dp))
            }
            state.errorMessage != null && state.holidays.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.errorMessage!!, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::loadHolidays) { Text("Reintentar") }
            }
            else -> LazyColumn(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "Calendario consultado en Nager.Date · ${state.holidays.size} fechas",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.errorMessage?.let { error ->
                    item { Text(error, color = MaterialTheme.colorScheme.error) }
                }
                items(state.holidays, key = { it.date }) { holiday -> HolidayCard(holiday) }
            }
        }
    }
}

@Composable
private fun HolidayCard(holiday: PublicHolidayDto) {
    val dateLabel = runCatching {
        val parsed = requireNotNull(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(holiday.date))
        SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CL")).format(parsed)
    }.getOrDefault(holiday.date)
    Card(modifier = Modifier.fillMaxWidth(), colors = panalCardColors()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(dateLabel.replaceFirstChar { it.titlecase(Locale("es", "CL")) }, fontWeight = FontWeight.SemiBold)
            Text(holiday.localName, style = MaterialTheme.typography.titleMedium)
            if (holiday.name != holiday.localName) {
                Text(holiday.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                if (holiday.global) "Feriado nacional" else "Feriado regional",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
