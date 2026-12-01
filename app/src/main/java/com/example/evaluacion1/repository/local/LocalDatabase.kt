package com.example.evaluacion1.repository.local

/** Storage boundary used by repositories so their rules can be tested without Android SQLite. */
interface LocalDatabase {
    fun ticketDao(): TicketDao
    fun commentDao(): CommentDao
    fun historyDao(): HistoryDao
    suspend fun <T> transaction(block: suspend () -> T): T
}
