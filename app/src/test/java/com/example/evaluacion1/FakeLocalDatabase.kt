package com.example.evaluacion1

import com.example.evaluacion1.repository.local.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class FakeLocalDatabase : LocalDatabase {
    private val ticketRows = MutableStateFlow<List<TicketEntity>>(emptyList())
    private val historyRows = MutableStateFlow<List<HistoryEntity>>(emptyList())
    private val commentRows = MutableStateFlow<List<CommentEntity>>(emptyList())

    private val ticketDao = object : TicketDao {
        override suspend fun remove(id: String) { ticketRows.value = ticketRows.value.filterNot { it.id == id } }
        override fun observeAll(): Flow<List<TicketEntity>> = ticketRows
        override fun observeById(id: String): Flow<TicketEntity?> = ticketRows.map { rows -> rows.firstOrNull { it.id == id } }
        override suspend fun getById(id: String): TicketEntity? = ticketRows.value.firstOrNull { it.id == id }
        override suspend fun lastId(): String? = ticketRows.value.maxOfOrNull { it.id }
        override suspend fun pendingCreates() = ticketRows.value.filter { it.localDelivery == com.example.evaluacion1.model.LocalDelivery.PENDING }
        override suspend fun count(): Int = ticketRows.value.size
        override suspend fun upsert(ticket: TicketEntity) { put(ticket) }
        override suspend fun upsertAll(tickets: List<TicketEntity>) { tickets.forEach { put(it) } }
        private fun put(ticket: TicketEntity) {
            ticketRows.value = ticketRows.value.filterNot { it.id == ticket.id } + ticket
        }
    }

    private val historyDao = object : HistoryDao {
        override suspend fun remove(id: String) { historyRows.value = historyRows.value.filterNot { it.ticketId == id } }
        override fun observeForTicket(ticketId: String): Flow<List<HistoryEntity>> =
            historyRows.map { rows -> rows.filter { it.ticketId == ticketId }.sortedWith(compareByDescending<HistoryEntity> { it.createdAt }.thenByDescending { it.id }) }
        override suspend fun insert(entry: HistoryEntity) { add(entry) }
        override suspend fun insertAll(entries: List<HistoryEntity>) { entries.forEach { add(it) } }
        private fun add(entry: HistoryEntity) {
            val id = if (entry.id == 0L) (historyRows.value.maxOfOrNull { it.id } ?: 0L) + 1L else entry.id
            historyRows.value = historyRows.value + entry.copy(id = id)
        }
    }

    private val commentDao = object : CommentDao {
        override suspend fun remove(id: String) { commentRows.value = commentRows.value.filterNot { it.ticketId == id } }
        override fun observeForTicket(ticketId: String): Flow<List<CommentEntity>> =
            commentRows.map { rows -> rows.filter { it.ticketId == ticketId }.sortedWith(compareBy<CommentEntity> { it.createdAt }.thenBy { it.id }) }
        override suspend fun insert(comment: CommentEntity) {
            val id = if (comment.id == 0L) (commentRows.value.maxOfOrNull { it.id } ?: 0L) + 1L else comment.id
            commentRows.value = commentRows.value + comment.copy(id = id)
        }
    }

    override fun ticketDao(): TicketDao = ticketDao
    override fun commentDao(): CommentDao = commentDao
    override fun historyDao(): HistoryDao = historyDao
    override suspend fun <T> transaction(block: suspend () -> T): T = block()
}
