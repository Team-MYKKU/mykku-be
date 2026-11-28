package com.example.mykku.util

import com.example.mykku.util.dbclean.CleanupVerification
import com.example.mykku.util.dbclean.NativeSql
import com.example.mykku.util.dbclean.SchemaCleanup
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.springframework.context.ApplicationContext
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate

class DatabaseCleaner : BeforeEachCallback {

    override fun beforeEach(extensionContext: ExtensionContext) {
        val context = SpringExtension.getApplicationContext(extensionContext)
        cleanup(context)
    }

    fun cleanup(context: ApplicationContext) {
        check(!TransactionSynchronizationManager.isActualTransactionActive()) { OUTSIDE_TRANSACTION }
        val em = context.getBean(EntityManager::class.java)
        val transactionTemplate = context.getBean(TransactionTemplate::class.java)

        val record = transactionTemplate.execute {
            em.clear()
            SchemaCleanup(NativeSql(em)).run()
        }
        if (CleanupVerification.ENABLED) {
            transactionTemplate.execute { CleanupVerification(NativeSql(em)).verify(requireNotNull(record)) }
        }
    }

    private companion object {
        const val OUTSIDE_TRANSACTION = "DatabaseCleaner는 테스트 트랜잭션 밖에서 돌아야 합니다. 바깥 트랜잭션에 합류하면 " +
            "TRUNCATE의 암묵 커밋이 그 트랜잭션을 끝내고, TRUNCATE할 테이블이 없으면 정리의 읽기 뷰가 테스트까지 남습니다. " +
            "BaseControllerTest·BaseDocumentTest 하위 테스트에는 @Transactional을 달지 않습니다"
    }
}
