package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.util.LogCapture
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock

@DisplayName("Hibernate 커밋 결과 관찰 - 관찰을 걸지 못하면 WARN을 남기고 커밋됐을 수 있다고 둬 롤백돼도 지우지 않는다 (BUG-22)")
class HibernateCommitOutcomeAdapterTest {

    @Test
    fun `현재 트랜잭션에 묶인 Hibernate 세션이 없으면 예외 없이 WARN 한 줄을 남기고 커밋됐을 수 있다고 답한다`() {
        val adapter = HibernateCommitOutcomeAdapter(mock<EntityManagerFactory>())

        val (outcome, warnings) = LogCapture(HibernateCommitOutcomeAdapter::class.java).use { logs ->
            adapter.watchCurrentTransaction() to logs.messages(Level.WARN)
        }

        assertThat(outcome.mayHaveCommitted()).isTrue()
        assertThat(warnings).containsExactly(
            "Hibernate 트랜잭션 완료를 지켜보지 못해 이 트랜잭션이 롤백돼도 올린 이미지를 남깁니다: " +
                "java.lang.IllegalStateException: 현재 트랜잭션에 묶인 Hibernate 세션이 없습니다"
        )
    }
}
