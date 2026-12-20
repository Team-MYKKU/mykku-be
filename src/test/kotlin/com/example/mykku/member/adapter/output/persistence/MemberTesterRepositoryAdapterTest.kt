package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("MemberRepositoryAdapter 테스터 표시 통합 테스트")
class MemberTesterRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Nested
    @DisplayName("매핑")
    inner class Mapping {

        @Test
        @DisplayName("is_tester가 참인 행을 findById로 읽으면 isTester가 참이고, 기본으로 넣은 회원은 거짓이다")
        fun `is_tester 컬럼을 읽는다`() {
            val tester = createAndSaveMember(memberId = "tester1", email = "t1@example.com", socialId = "s1").id
            val general = createAndSaveMember(memberId = "general1", email = "g1@example.com", socialId = "s2").id
            jdbcTemplate.update("UPDATE member SET is_tester = TRUE WHERE id = ?", tester)
            flushAndClear()

            assertThat(memberRepository.findById(MemberPk.of(tester))!!.isTester).isTrue()
            assertThat(memberRepository.findById(MemberPk.of(general))!!.isTester).isFalse()
        }
    }

    @Nested
    @DisplayName("updateTester 메서드는")
    inner class UpdateTester {

        @Test
        @DisplayName("참·거짓으로 바꾸면 참을 돌려주고 그 행의 is_tester만 바꾸며, 같은 값으로 다시 바꿔도 참이다")
        fun `지정과 해제`() {
            val target = createAndSaveMember(memberId = "target1", email = "a@example.com", socialId = "s1").id
            val other = createAndSaveMember(memberId = "other1", email = "b@example.com", socialId = "s2").id

            assertThat(memberRepository.updateTester(MemberPk.of(target), true)).isTrue()
            assertThat(memberRepository.updateTester(MemberPk.of(target), true)).isTrue()
            assertThat(isTesterRow(target)).isTrue()
            assertThat(isTesterRow(other)).isFalse()

            assertThat(memberRepository.updateTester(MemberPk.of(target), false)).isTrue()
            assertThat(isTesterRow(target)).isFalse()
        }

        @Test
        @DisplayName("없는 회원이면 거짓이고 아무 행도 바뀌지 않는다")
        fun `없는 회원`() {
            val other = createAndSaveMember().id

            assertThat(memberRepository.updateTester(MemberPk.of(other + 1000), true)).isFalse()

            assertThat(isTesterRow(other)).isFalse()
        }

        @Test
        @DisplayName("같은 트랜잭션에서 바꾸기 전에 읽어 둔 회원을 바꾼 뒤 다시 읽으면 새 값이다(영속성 컨텍스트를 비운다)")
        fun `바꾼 뒤 다시 읽으면 새 값`() {
            val target = MemberPk.of(createAndSaveMember().id)
            assertThat(memberRepository.findById(target)!!.isTester).isFalse()

            memberRepository.updateTester(target, true)

            assertThat(memberRepository.findById(target)!!.isTester).isTrue()
        }

        @Test
        @DisplayName("지정 뒤 읽은 회원의 프로필을 저장소 save로 저장해도 is_tester는 그대로다")
        fun `지정 뒤 프로필 저장`() {
            val target = MemberPk.of(createAndSaveMember(nickname = "원래닉").id)
            memberRepository.updateTester(target, true)
            val member = memberRepository.findById(target)!!

            member.updateProfile("새닉네임", null)
            memberRepository.save(member)
            flushAndClear()

            assertThat(isTesterRow(target.value)).isTrue()
            assertThat(memberRepository.findById(target)!!.nickname).isEqualTo("새닉네임")
        }
    }

    @Nested
    @DisplayName("findTesters 메서드는")
    inner class FindTesters {

        @Test
        @DisplayName("테스터만 id 오름차순으로 상한까지 읽는다")
        fun `테스터만 id 오름차순 상한`() {
            val ids = (1..4).map {
                createAndSaveMember(memberId = "m$it", email = "m$it@example.com", socialId = "s$it").id
            }
            listOf(ids[3], ids[0], ids[2]).forEach { memberRepository.updateTester(MemberPk.of(it), true) }

            assertThat(memberRepository.findTesters(10).map { it.id.value }).containsExactly(ids[0], ids[2], ids[3])
            assertThat(memberRepository.findTesters(2).map { it.id.value }).containsExactly(ids[0], ids[2])
            assertThat(memberRepository.findTesters(10)).allMatch { it.isTester }
        }

        @Test
        @DisplayName("테스터가 없으면 빈 목록이다")
        fun `테스터 없음`() {
            createAndSaveMember()

            assertThat(memberRepository.findTesters(10)).isEmpty()
        }
    }

    private fun isTesterRow(memberPk: Long): Boolean =
        jdbcTemplate.queryForObject("SELECT is_tester FROM member WHERE id = ?", Boolean::class.java, memberPk)!!
}
