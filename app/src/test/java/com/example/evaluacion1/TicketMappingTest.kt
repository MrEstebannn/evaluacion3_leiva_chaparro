package com.example.evaluacion1

import com.example.evaluacion1.model.*
import com.example.evaluacion1.repository.local.*
import com.example.evaluacion1.repository.remote.TicketDetail
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TicketMappingTest {
    private val ticket = Ticket("PS-1ff23e70-52b0-4c20-a732-3431f363a22d",
        "Falla de caja", "La caja dejó de responder.", Category.STORE, Priority.HIGH,
        TicketStatus.NEW, "Sucursal Maipú", "solicitante@panalbit.test", "Sofía",
        null, null, 123L, 456L)
    private val entry = HistoryEntry(1L, ticket.id, "Sofía", HistoryType.CREATED, "", null, 123L)

    @Test fun remoteJsonAndRoomPreserveTheSameTicketAndHistory() {
        val detail = TicketDetail(ticket, listOf(entry))
        val json = Gson()
        val decoded = json.fromJson(json.toJson(detail), TicketDetail::class.java)
        assertEquals(ticket, decoded.ticket.toEntity().toModel())
        assertEquals(entry, decoded.history.single().toEntity().toModel())
        assertNull(decoded.ticket.assigneeEmail)
        assertEquals("PS-1FF23E70", decoded.ticket.displayCode())
    }

    @Test fun localIdsRemainDistinctAndAssignedTicketsKeepTheirOwner() {
        val local = ticket.copy(id = "PNL-0025", status = TicketStatus.ASSIGNED,
            assigneeName = "Diego", assigneeEmail = "resolutor@panalbit.test")
        assertEquals(local, local.toEntity().toModel())
        assertEquals("PNL-0025 · Local", local.displayCode())
    }
}
