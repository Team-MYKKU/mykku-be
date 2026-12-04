package com.example.mykku.image

import jakarta.persistence.EntityManagerFactory
import jakarta.transaction.Synchronization
import org.hibernate.Session
import org.hibernate.resource.transaction.backend.jta.internal.StatusTranslator
import org.hibernate.resource.transaction.spi.TransactionStatus
import org.springframework.orm.jpa.EntityManagerFactoryUtils
import org.springframework.stereotype.Component

@Component
class HibernateCommitOutcomeAdapter(
    private val entityManagerFactory: EntityManagerFactory
) : CommitOutcomePort {

    override fun watchCurrentTransaction(): CommitOutcome = runCatching {
        val session = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory)
            ?.unwrap(Session::class.java) ?: return CommitOutcome.UNOBSERVED
        ObservedCompletion().also { session.transaction.registerSynchronization(it) }
    }.getOrDefault(CommitOutcome.UNOBSERVED)

    private class ObservedCompletion : Synchronization, CommitOutcome {
        @Volatile
        private var status: TransactionStatus? = null

        override fun beforeCompletion() {}

        override fun afterCompletion(status: Int) {
            this.status = runCatching { StatusTranslator.translate(status) }.getOrNull()
        }

        override fun commitCallFailed(): Boolean = status == TransactionStatus.FAILED_COMMIT
    }
}
