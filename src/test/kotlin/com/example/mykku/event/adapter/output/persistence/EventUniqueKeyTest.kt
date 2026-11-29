package com.example.mykku.event.adapter.output.persistence

import org.assertj.core.api.Assertions.assertThat
import org.hibernate.exception.ConstraintViolationException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.dao.DataIntegrityViolationException
import java.sql.SQLException

@DisplayName("이벤트 유니크 제약 위반 판별 테스트")
class EventUniqueKeyTest {

    @ParameterizedTest(name = "{displayName} [{0} ← {1}]")
    @CsvSource(
        "ATTENDANCE, uk_event_attendance_event_member_date",
        "ATTENDANCE, event_attendance.uk_event_attendance_event_member_date",
        "ENTRY, uk_event_entry_event_member",
        "ENTRY, event_entry.uk_event_entry_event_member"
    )
    @DisplayName("제약 이름이 그 유니크 제약이면 테이블 접두가 있어도 그 제약의 위반이다")
    fun `판별 - 자기 유니크 제약`(key: EventUniqueKey, constraintName: String) {
        assertThat(key.isViolatedBy(violation(constraintName))).isTrue()
    }

    @ParameterizedTest(name = "{displayName} [{0} ← {1}]")
    @CsvSource(
        "ATTENDANCE, fk_event_attendance_event",
        "ATTENDANCE, fk_event_attendance_member",
        "ATTENDANCE, event_attendance.uk_event_attendance_event_member",
        "ATTENDANCE, event_attendance.xuk_event_attendance_event_member_date",
        "ATTENDANCE, uk_event_attendance_event_member_date.other",
        "ATTENDANCE, uk_event_participation_member_event",
        "ATTENDANCE, event_entry.uk_event_entry_event_member",
        "ENTRY, fk_event_entry_event",
        "ENTRY, fk_event_entry_member",
        "ENTRY, event_entry.uk_event_entry_event",
        "ENTRY, event_entry.xuk_event_entry_event_member",
        "ENTRY, uk_event_entry_event_member.other",
        "ENTRY, uk_event_entry_event_member_date",
        "ENTRY, event_participation.uk_event_participation_member_event",
        "ENTRY, event_attendance.uk_event_attendance_event_member_date"
    )
    @DisplayName("다른 제약(외래 키, 비슷한 이름, 다른 테이블의 유니크 제약)의 위반은 그 제약의 위반이 아니다")
    fun `판별 - 다른 제약`(key: EventUniqueKey, constraintName: String) {
        assertThat(key.isViolatedBy(violation(constraintName))).isFalse()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(EventUniqueKey::class)
    @DisplayName("제약 이름을 알 수 없거나 Hibernate 원인이 없으면 유니크 제약 위반으로 보지 않는다")
    fun `판별 - 제약 이름 없음`(key: EventUniqueKey) {
        assertThat(key.isViolatedBy(violation(null))).isFalse()
        assertThat(key.isViolatedBy(DataIntegrityViolationException("no cause"))).isFalse()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(EventUniqueKey::class)
    @DisplayName("원인 사슬 깊이 있는 Hibernate 예외의 제약 이름도 본다")
    fun `판별 - 감싼 원인`(key: EventUniqueKey) {
        val wrapped = RuntimeException("outer", violation(key.constraintName))

        assertThat(key.isViolatedBy(wrapped)).isTrue()
    }

    @Test
    @DisplayName("제약 이름은 마이그레이션의 유니크 제약 이름과 같다(V35 출석, V36 응모)")
    fun `제약 이름`() {
        assertThat(EventUniqueKey.ATTENDANCE.constraintName).isEqualTo("uk_event_attendance_event_member_date")
        assertThat(EventUniqueKey.ENTRY.constraintName).isEqualTo("uk_event_entry_event_member")
    }

    private fun violation(constraintName: String?): DataIntegrityViolationException {
        val root = SQLException("Duplicate entry", "23000", 1062)
        val cause = ConstraintViolationException("Duplicate entry", root, constraintName)
        return DataIntegrityViolationException("could not execute statement", cause)
    }
}
