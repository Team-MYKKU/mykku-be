package com.example.mykku.util

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.PersistenceContext
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.hibernate.stat.Statistics
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("HibernateStatisticsDelta - SQL 수를 전후 차이로 세고 통계의 켜짐 상태와 이미 쌓인 수를 건드리지 않는다 (교차 리뷰 5)")
class HibernateStatisticsDeltaTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @PersistenceContext
    private lateinit var entityManager: EntityManager

    @Test
    @DisplayName("통계가 꺼져 있었으면 재는 동안만 켜고 다시 끄며, 잰 동작의 SQL만 센다")
    fun countsOnlyMeasuredStatementsAndRestoresDisabledStatistics() {
        withStatisticsEnabled(false) {
            val counted = HibernateStatisticsDelta(entityManagerFactory).statements { selectRoles(2) }

            assertThat(counted).isEqualTo(2L)
            assertThat(statistics().isStatisticsEnabled).isFalse()
        }
    }

    @Test
    @DisplayName("통계가 켜져 있었으면 잰 뒤에도 켜져 있고 앞서 쌓인 SQL 수를 지우지 않는다")
    fun keepsEnabledStatisticsAndEarlierCounts() {
        withStatisticsEnabled(true) {
            selectRoles(1)
            val before = statistics().prepareStatementCount

            val counted = HibernateStatisticsDelta(entityManagerFactory).statements { selectRoles(2) }

            assertThat(counted).isEqualTo(2L)
            assertThat(statistics().isStatisticsEnabled).isTrue()
            assertThat(statistics().prepareStatementCount).isEqualTo(before + counted)
        }
    }

    @Test
    @DisplayName("쿼리별 실행 수와 읽은 행 수·엔티티 수도 잰 동작의 몫만 센다")
    fun countsQueryExecutionsRowsAndEntitiesOfMeasuredActionOnly() {
        listOf("통계 칭호 1", "통계 칭호 2").forEach { createAndSaveRole(name = it) }
        flushAndClear()
        val roles = roleJpaRepository.count()
        withStatisticsEnabled(true) {
            selectRoles(1)
            val delta = HibernateStatisticsDelta(entityManagerFactory)

            val executions = delta.queryExecutions({ it == ROLES_QUERY }) { selectRoles(3) }
            val work = delta.work { selectRoles(1) }

            assertThat(executions).isEqualTo(3L)
            assertThat(work).isEqualTo(HibernateStatisticsDelta.Work(1, entityLoads = roles, rowsReturned = roles))
        }
    }

    private fun selectRoles(times: Int) {
        repeat(times) {
            entityManager.createQuery(ROLES_QUERY, RoleJpaEntity::class.java).resultList
            flushAndClear()
        }
    }

    private fun withStatisticsEnabled(enabled: Boolean, check: () -> Unit) {
        val previous = statistics().isStatisticsEnabled
        statistics().isStatisticsEnabled = enabled
        try {
            check()
        } finally {
            statistics().isStatisticsEnabled = previous
        }
    }

    private fun statistics(): Statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics

    private companion object {
        const val ROLES_QUERY = "SELECT r FROM RoleJpaEntity r"
    }
}
