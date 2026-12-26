package com.example.mykku.util

import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate

class ListRace(
    private val transactionManager: PlatformTransactionManager,
    private val change: () -> Unit
) {
    private var changed = false

    fun afterRead() {
        if (changed) return
        changed = true
        TransactionTemplate(transactionManager).apply {
            propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        }.executeWithoutResult { change() }
    }

    fun <T : Any> within(isolation: Isolation, read: () -> T): T {
        val level = isolation.level ?: return read()
        return TransactionTemplate(transactionManager).apply {
            isReadOnly = true
            isolationLevel = level
        }.execute { read() }!!
    }

    enum class Isolation(val level: Int?) {
        NO_TRANSACTION(null),
        READ_COMMITTED(TransactionDefinition.ISOLATION_READ_COMMITTED),
        REPEATABLE_READ(TransactionDefinition.ISOLATION_REPEATABLE_READ)
    }

    data class Answer(val ids: List<Long?>, val total: Long)
}
