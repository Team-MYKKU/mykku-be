package com.example.mykku.common.observation

import org.springframework.context.ApplicationEventPublisher
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CopyOnWriteArrayList

class TransactionRecordingPublisher(private val delegate: ApplicationEventPublisher) : ApplicationEventPublisher {

    private val records = CopyOnWriteArrayList<Published>()

    val published: List<Published>
        get() = records.toList()

    override fun publishEvent(event: Any) {
        val inTransaction = TransactionSynchronizationManager.isActualTransactionActive()
        records.add(Published(event.javaClass.simpleName, inTransaction))
        delegate.publishEvent(event)
    }

    data class Published(val event: String, val inTransaction: Boolean)
}
