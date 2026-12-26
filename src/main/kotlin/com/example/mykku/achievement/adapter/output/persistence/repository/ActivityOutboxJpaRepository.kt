package com.example.mykku.achievement.adapter.output.persistence.repository

import com.example.mykku.achievement.adapter.output.persistence.entity.ActivityOutboxJpaEntity
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
interface ActivityOutboxJpaRepository : JpaRepository<ActivityOutboxJpaEntity, Long> {

    @Modifying
    @Query(
        value = "DELETE FROM activity_outbox WHERE id = :id AND attempts < :maxAttempts",
        nativeQuery = true
    )
    fun deleteRetryableById(@Param("id") id: Long, @Param("maxAttempts") maxAttempts: Int): Int

    @Query(
        "SELECT o FROM ActivityOutboxJpaEntity o WHERE o.memberId = :memberId " +
            "AND o.id > :afterId AND o.id < :id AND o.attempts < :maxAttempts ORDER BY o.id"
    )
    fun findPendingBetween(
        @Param("memberId") memberId: Long,
        @Param("afterId") afterId: Long,
        @Param("id") id: Long,
        @Param("maxAttempts") maxAttempts: Int,
        pageable: Pageable
    ): List<ActivityOutboxJpaEntity>

    @Query(
        "SELECT o FROM ActivityOutboxJpaEntity o " +
            "WHERE o.createdAt < :createdBefore AND o.attempts < :maxAttempts AND o.id > :afterId ORDER BY o.id"
    )
    fun findRetryable(
        @Param("createdBefore") createdBefore: LocalDateTime,
        @Param("maxAttempts") maxAttempts: Int,
        @Param("afterId") afterId: Long,
        pageable: Pageable
    ): List<ActivityOutboxJpaEntity>

    @Query(
        "SELECT o FROM ActivityOutboxJpaEntity o " +
            "WHERE o.createdAt < :createdBefore AND o.attempts < :maxAttempts AND o.id > :afterId " +
            "AND o.memberId NOT IN :excludedMemberIds ORDER BY o.id"
    )
    fun findRetryableExcluding(
        @Param("createdBefore") createdBefore: LocalDateTime,
        @Param("maxAttempts") maxAttempts: Int,
        @Param("afterId") afterId: Long,
        @Param("excludedMemberIds") excludedMemberIds: Collection<Long>,
        pageable: Pageable
    ): List<ActivityOutboxJpaEntity>

    @Modifying
    @Query(
        value = "UPDATE activity_outbox SET attempts = attempts + 1 WHERE id = :id AND attempts < :maxAttempts",
        nativeQuery = true
    )
    fun increaseAttempts(@Param("id") id: Long, @Param("maxAttempts") maxAttempts: Int): Int

    @Query("SELECT o.attempts FROM ActivityOutboxJpaEntity o WHERE o.id = :id")
    fun findAttemptsById(@Param("id") id: Long): Int?
}
