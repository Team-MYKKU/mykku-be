package com.example.mykku.image

import jakarta.persistence.EntityManagerFactory
import jakarta.transaction.Synchronization
import org.hibernate.Session
import org.hibernate.resource.transaction.backend.jta.internal.StatusTranslator
import org.hibernate.resource.transaction.spi.TransactionStatus
import org.slf4j.LoggerFactory
import org.springframework.orm.jpa.EntityManagerFactoryUtils
import org.springframework.stereotype.Component

@Component
class HibernateCommitOutcomeAdapter(
    private val entityManagerFactory: EntityManagerFactory
) : CommitOutcomePort {

    override fun watchCurrentTransaction(): CommitOutcome = try {
        val session = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory)
            ?.unwrap(Session::class.java) ?: error(NO_TRANSACTIONAL_SESSION)
        ObservedCompletion().also { session.transaction.registerSynchronization(it) }
    } catch (e: Exception) {
        log.warn(NOT_WATCHED, e.toString())
        CommitOutcome.UNKNOWN
    }

    private class ObservedCompletion : Synchronization, CommitOutcome {
        @Volatile
        private var status: TransactionStatus? = null

        override fun beforeCompletion() {}

        override fun afterCompletion(status: Int) {
            this.status = runCatching { StatusTranslator.translate(status) }.getOrNull()
        }

        override fun mayHaveCommitted(): Boolean = status !in ROLLBACK_CONFIRMED
    }

    private companion object {
        val log = LoggerFactory.getLogger(HibernateCommitOutcomeAdapter::class.java)
        val ROLLBACK_CONFIRMED = setOf(TransactionStatus.ROLLED_BACK, TransactionStatus.FAILED_ROLLBACK)
        const val NO_TRANSACTIONAL_SESSION = "현재 트랜잭션에 묶인 Hibernate 세션이 없습니다"
        const val NOT_WATCHED = "Hibernate 트랜잭션 완료를 지켜보지 못해 이 트랜잭션이 롤백돼도 올린 이미지를 남깁니다: {}"
    }
}
