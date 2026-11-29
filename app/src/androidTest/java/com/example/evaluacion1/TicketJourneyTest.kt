package com.example.evaluacion1

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Uses a dedicated emulator, an empty session and a running tickets service. */
class TicketJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(60_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun login(account: String) {
        waitFor(hasText(account))
        ui.onNodeWithText(account).performScrollTo().performClick()
        ui.onNodeWithText("Ingresar").performScrollTo().performClick()
        waitFor(hasText("Bandeja de solicitudes"))
    }

    private fun switchAccount() {
        ui.onNodeWithContentDescription("Volver").performClick()
        waitFor(hasContentDescription("Cerrar sesión"))
        ui.onNodeWithContentDescription("Cerrar sesión").performClick()
    }

    @Test fun requesterOperatorAndAdminCompleteTicketLifecycle() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("ticketWorkflow") == "true")
        waitFor(hasText("Ingresar") or hasContentDescription("Cerrar sesión"))
        if (ui.onAllNodesWithContentDescription("Cerrar sesión").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithContentDescription("Cerrar sesión").performClick()
        }
        val title = "Prueba de terreno " + System.currentTimeMillis()
        login("Solicitante · Sofía Rojas")
        ui.onNodeWithText("Nueva solicitud", useUnmergedTree = true).performClick()
        waitFor(hasText("Título"))
        ui.onNodeWithText("Título").performTextInput(title)
        ui.onNodeWithText("Descripción").performTextInput("La terminal requiere una revisión de red.")
        ui.onNodeWithText("Sucursal Providencia").performScrollTo().performClick()
        ui.onNodeWithText("Crear solicitud").performScrollTo().performClick()
        waitFor(hasContentDescription("Compartir resumen"))
        ui.onNodeWithContentDescription("Compartir resumen").assertExists()
        switchAccount()

        login("Resolutor · Diego Pérez")
        waitFor(hasText(title))
        ui.onNodeWithText(title).performClick()
        waitFor(hasText("Pasar a Asignado"))
        ui.onNodeWithText("Pasar a Asignado").performClick()
        ui.onNodeWithText("Nota del cambio").performTextInput("Inicio de la revisión")
        ui.onNodeWithText("Confirmar").performClick()
        waitFor(hasText("Estado actualizado"))
        switchAccount()

        login("Administrador · Andrea Díaz")
        waitFor(hasText(title))
        ui.onNodeWithText(title).performClick()
        waitFor(hasContentDescription("Eliminar solicitud"))
        ui.onNodeWithText("Asignado").assertExists()
        ui.onNodeWithContentDescription("Eliminar solicitud").performClick()
        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithText(title).assertExists()
        ui.onNodeWithContentDescription("Eliminar solicitud").performClick()
        ui.onNodeWithText("Eliminar", substring = false).performClick()
        waitFor(hasText("Bandeja de solicitudes"))
        ui.onNodeWithText(title).assertDoesNotExist()
        ui.onNodeWithContentDescription("Cerrar sesión").performClick()
    }
}
