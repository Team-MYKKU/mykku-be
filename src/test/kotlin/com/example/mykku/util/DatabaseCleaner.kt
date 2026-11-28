package com.example.mykku.util

import com.example.mykku.util.dbclean.NativeSql
import com.example.mykku.util.dbclean.SchemaTables
import com.example.mykku.util.dbclean.TableTruncation
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.springframework.context.ApplicationContext
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.transaction.support.TransactionTemplate

class DatabaseCleaner : BeforeEachCallback {

    override fun beforeEach(extensionContext: ExtensionContext) {
        val context = SpringExtension.getApplicationContext(extensionContext)
        cleanup(context)
    }

    fun cleanup(context: ApplicationContext) {
        val em = context.getBean(EntityManager::class.java)
        val transactionTemplate = context.getBean(TransactionTemplate::class.java)

        transactionTemplate.execute {
            em.clear()
            truncateTables(NativeSql(em))
            null
        }
    }

    private fun truncateTables(sql: NativeSql) {
        TableTruncation(sql).truncate(SchemaTables.current(sql).names)
    }
}
