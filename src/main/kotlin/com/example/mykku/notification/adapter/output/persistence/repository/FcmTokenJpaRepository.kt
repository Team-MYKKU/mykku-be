package com.example.mykku.notification.adapter.output.persistence.repository

import com.example.mykku.notification.adapter.output.persistence.entity.FcmTokenJpaEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.Optional

@Repository
interface FcmTokenJpaRepository : JpaRepository<FcmTokenJpaEntity, Long> {

    @Query("SELECT f FROM FcmTokenJpaEntity f WHERE f.member.id = :memberId")
    fun findAllByMemberId(@Param("memberId") memberId: Long): List<FcmTokenJpaEntity>

    @Query("SELECT f FROM FcmTokenJpaEntity f WHERE f.member.id = :memberId AND f.deviceId = :deviceId")
    fun findByMemberIdAndDeviceId(
        @Param("memberId") memberId: Long,
        @Param("deviceId") deviceId: String
    ): Optional<FcmTokenJpaEntity>

    @Modifying
    @Query("DELETE FROM FcmTokenJpaEntity f WHERE f.member.id = :memberId AND f.deviceId = :deviceId")
    fun deleteByMemberIdAndDeviceId(@Param("memberId") memberId: Long, @Param("deviceId") deviceId: String)

    @Query("SELECT f.id FROM FcmTokenJpaEntity f WHERE f.token = :token AND f.member.id <> :memberId")
    fun findIdsByTokenAndMemberIdNot(@Param("token") token: String, @Param("memberId") memberId: Long): List<Long>

    @Modifying
    @Query("DELETE FROM FcmTokenJpaEntity f WHERE f.id = :id AND f.token = :token AND f.member.id <> :memberId")
    fun deleteByIdAndTokenAndMemberIdNot(
        @Param("id") id: Long,
        @Param("token") token: String,
        @Param("memberId") memberId: Long
    ): Int
}
