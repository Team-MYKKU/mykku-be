package com.example.mykku.fannote.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNotePageJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNotePageJpaRepository
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("덕질노트 상세 조회의 토큰 상태별 응답과 FANNOTE_VIEW 집계·'초보 오타쿠' 칭호 통합 테스트")
class FanNoteDetailViewCountControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var fanNotePageJpaRepository: FanNotePageJpaRepository

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    private lateinit var firstViewTitle: RoleJpaEntity
    private lateinit var bystander: MemberJpaEntity
    private lateinit var viewer: MemberJpaEntity
    private var fanNoteId: Long = 0

    @BeforeEach
    fun setUp() {
        firstViewTitle = roleJpaRepository.save(
            RoleJpaEntity(name = TitleThreshold.FANNOTE_FIRST.roleName, description = "덕질노트 1회 열람")
        )
        bystander = createAndSaveMember(memberId = "fnbystander", email = "fnbystander@example.com", socialId = "fnb")
        viewer = createAndSaveMember(memberId = "fnviewer", email = "fnviewer@example.com", socialId = "fnviewer")
        fanNoteId = saveFanNoteWithPages()
    }

    @Test
    @DisplayName("덕질노트 상세 조회 - 'Bearer invalid'면 200이고 본문이 헤더 없는 조회와 같으며 집계·member_role·member.role_id가 그대로다")
    fun `getFanNoteDetail - 위조 토큰은 비로그인 조회라 집계와 칭호가 생기지 않는다`() {
        assertSameBodyAsAnonymous("Bearer invalid")

        assertNoViewCountedAndNoTitle()
    }

    @Test
    @DisplayName("덕질노트 상세 조회 - 그 회원의 리프레시 토큰이면 200이고 본문이 헤더 없는 조회와 같으며 집계·member_role·member.role_id가 그대로다")
    fun `getFanNoteDetail - 리프레시 토큰은 비로그인 조회라 집계와 칭호가 생기지 않는다`() {
        assertSameBodyAsAnonymous(JwtTestTokens.bearer(jwtTestTokens.refresh(viewer.id)))

        assertNoViewCountedAndNoTitle()
    }

    @Test
    @DisplayName("덕질노트 상세 조회 - 대조: 같은 회원의 유효한 액세스 토큰이면 FANNOTE_VIEW 집계 1과 '초보 오타쿠' member_role·member.role_id가 생긴다")
    fun `getFanNoteDetail - 유효한 액세스 토큰은 집계 1과 칭호를 남긴다`() {
        getDetail(fanNoteId, getBearerToken(viewer.id)).statusCode(200)

        assertThat(fanNoteViewCountOf(viewer.id)).isEqualTo(1L)
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(viewer.id).map { it.role.id })
            .containsExactly(firstViewTitle.id)
        assertThat(memberJpaRepository.findById(viewer.id).get().role?.id).isEqualTo(firstViewTitle.id)
        assertThat(fanNoteViewCountOf(bystander.id)).isNull()
    }

    @Test
    @DisplayName("덕질노트 상세 조회 - 유효한 액세스 토큰이어도 없는 ID면 404 FN001이고 집계·member_role·member.role_id가 그대로다")
    fun `getFanNoteDetail - 없는 덕질노트는 404 FN001이고 집계와 칭호가 생기지 않는다`() {
        getDetail(fanNoteId + 100, getBearerToken(viewer.id))
            .statusCode(404)
            .body("code", equalTo(FanNoteErrorCode.FAN_NOTE_NOT_FOUND.code))
            .body("message", equalTo(FanNoteErrorCode.FAN_NOTE_NOT_FOUND.message))

        assertNoViewCountedAndNoTitle()
    }

    private fun assertSameBodyAsAnonymous(authorization: String) {
        val anonymousBody = getDetail(fanNoteId, null).statusCode(200).extract().asString()

        getDetail(fanNoteId, authorization)
            .statusCode(200)
            .body(equalTo(anonymousBody))
    }

    private fun assertNoViewCountedAndNoTitle() {
        assertThat(memberActivityCountJpaRepository.findAll()).isEmpty()
        assertThat(memberRoleJpaRepository.findAll()).isEmpty()
        assertThat(memberJpaRepository.findById(viewer.id).get().role).isNull()
    }

    private fun fanNoteViewCountOf(memberPk: Long): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, ActivityType.FANNOTE_VIEW)?.count

    private fun getDetail(id: Long, authorization: String?): ValidatableResponse {
        val request = RestAssured.given()
        authorization?.let { request.header("Authorization", it) }
        return request.`when`().get("/api/v1/fan-notes/{fanNoteId}", id).then()
    }

    private fun saveFanNoteWithPages(): Long {
        val fanNote = fanNoteJpaRepository.save(
            FanNoteJpaEntity(
                title = "집계 덕질노트",
                subtitle = "집계 부제",
                content = "집계 본문",
                productionDate = LocalDate.of(2024, 2, 1),
                coverImageUrl = "https://test-bucket.s3.amazonaws.com/fan-note/count-cover.jpg"
            )
        )
        listOf(1, 2).forEach { number ->
            fanNotePageJpaRepository.save(
                FanNotePageJpaEntity(pageNumber = number, imageUrl = "$PAGE_URL_PREFIX-$number.jpg", fanNote = fanNote)
            )
        }
        return fanNote.id!!
    }

    companion object {
        private const val PAGE_URL_PREFIX = "https://test-bucket.s3.amazonaws.com/fan-note/count-page"
    }
}
