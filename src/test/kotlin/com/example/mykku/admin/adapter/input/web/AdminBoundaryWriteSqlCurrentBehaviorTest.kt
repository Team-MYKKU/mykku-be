package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNotePageJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNotePageJpaRepository
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.exception.RoleErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import java.time.LocalDate

@DisplayName("어드민 칭호·덕질노트·게시판 쓰기의 검사 순서·SQL 순서·DB 결과 현재 동작 (P36-① ARCH-04·07·11 기준)")
class AdminBoundaryWriteSqlCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var fanNotePageJpaRepository: FanNotePageJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Value("\${spring.jpa.open-in-view:true}")
    private var openInView: Boolean = true

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("덕질노트 삭제는 덕질노트·페이지를 읽고 페이지를 지운 뒤 덕질노트를 지운다 (ARCH-11 뒤 existsById 조회가 빠진다)")
    fun `덕질노트 삭제 SQL`() {
        val fanNote = saveFanNote("지울 덕질노트")
        savePages(fanNote, "p1.jpg", "p2.jpg")
        val kept = saveFanNote("남는 덕질노트")
        savePages(kept, "kept.jpg")

        val sql = captureSql { admin().delete(FAN_NOTE_PATH, fanNote.id).then().statusCode(200) }

        assertThat(sql).containsExactly(*FAN_NOTE_DELETE_SQL)
        assertThat(fanNoteJpaRepository.findAll().map { it.title }).containsExactly("남는 덕질노트")
        assertThat(fanNotePageJpaRepository.findAll().map { it.imageUrl }).containsExactly("kept.jpg")
    }

    @Test
    @DisplayName("없는 덕질노트 삭제는 404 FN001이고 덕질노트 조회 한 번 뒤 쓰기가 없다")
    fun `없는 덕질노트 삭제 SQL`() {
        val sql = captureSql {
            admin().delete(FAN_NOTE_PATH, MISSING_ID).then().statusCode(404)
                .body("code", equalTo(FanNoteErrorCode.FAN_NOTE_NOT_FOUND.code))
        }

        assertThat(sql).containsExactly("select fan_note")
    }

    @Test
    @DisplayName("칭호 생성은 insert 한 번이고 이름·설명이 그대로 저장된다")
    fun `칭호 생성 SQL`() {
        val sql = captureSql {
            admin().body(mapOf("name" to "새칭호", "description" to "설명")).post(ROLES_PATH)
                .then().statusCode(201).body("data.name", equalTo("새칭호"))
        }

        assertThat(sql).containsExactly("insert role")
        assertThat(roleJpaRepository.findAll().map { it.name to it.description }).containsExactly("새칭호" to "설명")
    }

    @Test
    @DisplayName("칭호 수정은 칭호 조회 뒤 update 한 번이고, 조건 키 칭호도 이름이 같으면 설명만 바뀐다")
    fun `칭호 수정 SQL`() {
        val role = saveRole("옛칭호")
        val awardRole = saveRole(AWARD_ROLE_NAME)

        val renamed = captureSql { putRole(role.id, "새칭호", "새 설명").statusCode(200) }
        val describedOnly = captureSql { putRole(awardRole.id, AWARD_ROLE_NAME, "조건 설명").statusCode(200) }

        assertThat(renamed).containsExactly("select role", "update role")
        assertThat(describedOnly).containsExactly("select role", "update role")
        assertThat(roleJpaRepository.findAll().map { it.name to it.description })
            .containsExactlyInAnyOrder("새칭호" to "새 설명", AWARD_ROLE_NAME to "조건 설명")
    }

    @Test
    @DisplayName("조건 키 칭호의 이름을 바꾸면 400 RL105이고 칭호 조회 뒤 쓰기가 없다")
    fun `조건 키 칭호 이름 변경 SQL`() {
        val awardRole = saveRole(AWARD_ROLE_NAME)

        val sql = captureSql {
            putRole(awardRole.id, "바뀐 이름", "설명").statusCode(400)
                .body("code", equalTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY.code))
        }

        assertThat(sql).containsExactly("select role")
        assertThat(roleJpaRepository.findAll().map { it.name }).containsExactly(AWARD_ROLE_NAME)
    }

    @Test
    @DisplayName("칭호 삭제는 칭호 조회 → 대표 칭호 사용 확인 → 보유 칭호 사용 확인 → delete 순서다")
    fun `칭호 삭제 SQL`() {
        val role = saveRole("지울칭호")

        val sql = captureSql { admin().delete(ROLE_PATH, role.id).then().statusCode(200) }

        assertThat(sql).containsExactly("select role", "select member", "select member_role", "delete role")
        assertThat(roleJpaRepository.existsById(requirePersistedId(role.id, "RoleJpaEntity"))).isFalse()
    }

    @Test
    @DisplayName("대표 칭호로 쓰이는 조건 키 칭호 삭제는 RL102보다 RL105가 먼저다")
    fun `조건 키 칭호 삭제는 사용 여부보다 먼저 막는다`() {
        val awardRole = saveRole(AWARD_ROLE_NAME)
        createAndSaveMember(role = awardRole)

        val sql = captureSql {
            admin().delete(ROLE_PATH, awardRole.id).then().statusCode(400)
                .body("code", equalTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY.code))
        }

        assertThat(sql).containsExactly("select role")
    }

    @Test
    @DisplayName("보유 칭호로만 쓰이는 칭호 삭제는 두 사용 확인 뒤 400 RL102이고 쓰기가 없다")
    fun `보유 칭호로 쓰이는 칭호 삭제 SQL`() {
        val owned = saveRole("보유칭호")
        val member = createAndSaveMember()
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = owned))

        val sql = captureSql {
            admin().delete(ROLE_PATH, owned.id).then().statusCode(400)
                .body("code", equalTo(RoleErrorCode.ROLE_IN_USE.code))
        }

        assertThat(sql).containsExactly("select role", "select member", "select member_role")
    }

    @Test
    @DisplayName("글 없는 게시판 삭제는 글 수 → 게시판 조회 → delete 순서이고 처리 방식은 보지 않는다")
    fun `글 없는 게시판 삭제 SQL`() {
        val board = createAndSaveBoard(title = "빈 게시판")

        val sql = captureSql { deleteBoard(board, "?feedAction=MOVE&targetBoardId=$MISSING_ID").statusCode(200) }

        assertThat(sql).containsExactly("select feed", "select board", "delete board")
    }

    @Test
    @DisplayName("없는 게시판 삭제는 글 수를 센 뒤 404 BO001이다")
    fun `없는 게시판 삭제 SQL`() {
        val sql = captureSql {
            deleteBoardId(MISSING_ID, "").statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        }

        assertThat(sql).containsExactly("select feed", "select board")
    }

    @Test
    @DisplayName("글 있는 게시판을 처리 방식 없이 지우면 409 BO301이고 쓰기가 없다")
    fun `처리 방식 없는 게시판 삭제 SQL`() {
        val board = createAndSaveBoard(title = "글 게시판")
        saveFeed(board)

        val sql = captureSql {
            deleteBoard(board, "").statusCode(409).body("code", equalTo(BoardErrorCode.BOARD_HAS_FEEDS.code))
        }

        assertThat(sql).containsExactly("select feed", "select board")
    }

    @Test
    @DisplayName("MOVE 삭제는 대상 확인 → 글 이동 → 게시판을 다시 읽고 delete 순서다")
    fun `MOVE 게시판 삭제 SQL`() {
        val board = createAndSaveBoard(title = "옮길 게시판")
        val target = createAndSaveBoard(title = "대상 게시판")
        val feed = saveFeed(board)

        val sql = captureSql { deleteBoard(board, "?feedAction=MOVE&targetBoardId=${target.id}").statusCode(200) }

        assertThat(sql).containsExactly(*MOVE_DELETE_SQL)
        assertThat(feedJpaRepository.findById(requirePersistedId(feed.id, "FeedJpaEntity")).get().board.id)
            .isEqualTo(target.id)
        assertThat(boardJpaRepository.findAll().map { it.title }).containsExactly("대상 게시판")
    }

    @Test
    @DisplayName("MOVE 대상이 자기 자신이면 400 BO101이고 대상 존재 확인과 쓰기가 없다")
    fun `MOVE 대상이 자기 자신인 게시판 삭제 SQL`() {
        val board = createAndSaveBoard(title = "글 게시판")
        saveFeed(board)

        val sql = captureSql {
            deleteBoard(board, "?feedAction=MOVE&targetBoardId=${board.id}").statusCode(400)
                .body("code", equalTo(BoardErrorCode.MOVE_TARGET_SAME_BOARD.code))
        }

        assertThat(sql).containsExactly("select feed", "select board")
    }

    @Test
    @DisplayName("DELETE 삭제는 글 행을 잠근 뒤(교차 리뷰) 글을 지우고 게시판을 지우며 다른 게시판 글은 남긴다")
    fun `DELETE 게시판 삭제 SQL`() {
        val board = createAndSaveBoard(title = "지울 게시판")
        val other = createAndSaveBoard(title = "남는 게시판")
        saveFeed(board)
        val kept = saveFeed(other)

        val sql = captureSql { deleteBoard(board, "?feedAction=DELETE").statusCode(200) }

        assertThat(sql).containsExactly(*DELETE_DELETE_SQL)
        assertThat(feedJpaRepository.findAll().map { it.id }).containsExactly(kept.id)
    }

    private fun admin() = RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).`when`()

    private fun putRole(id: Long?, name: String, description: String): ValidatableResponse =
        admin().body(mapOf("name" to name, "description" to description)).put(ROLE_PATH, id).then()

    private fun deleteBoard(board: BoardJpaEntity, query: String): ValidatableResponse =
        deleteBoardId(requirePersistedId(board.id, "BoardJpaEntity"), query)

    private fun deleteBoardId(id: Long, query: String): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId).`when`().delete("/admin/api/v1/boards/$id$query").then()

    private fun saveRole(name: String): RoleJpaEntity =
        roleJpaRepository.save(RoleJpaEntity(name = name, description = "설명"))

    private fun saveFeed(board: BoardJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "글", content = "내용", board = board, member = null))

    private fun saveFanNote(title: String): FanNoteJpaEntity =
        fanNoteJpaRepository.save(
            FanNoteJpaEntity(
                title = title,
                subtitle = null,
                content = null,
                productionDate = LocalDate.of(2026, 1, 1),
                coverImageUrl = "$title-cover.jpg"
            )
        )

    private fun savePages(fanNote: FanNoteJpaEntity, vararg urls: String) {
        urls.forEachIndexed { index, url ->
            val page = FanNotePageJpaEntity(pageNumber = index + 1, imageUrl = url, fanNote = fanNote)
            fanNotePageJpaRepository.save(page)
        }
    }

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { shape(it.formattedMessage) } }
                .filterNot { it.startsWith("select admin") }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun shape(sql: String): String {
        val lower = sql.trim().lowercase().replace(WS, " ")
        val table = TABLE.find(lower.substringAfter(TABLE_KEYWORD.find(lower)?.value ?: ""))?.value
        return "${lower.substringBefore(' ')} $table"
    }

    private companion object {
        const val ROLES_PATH = "/admin/api/v1/roles"
        const val ROLE_PATH = "/admin/api/v1/roles/{roleId}"
        const val FAN_NOTE_PATH = "/admin/api/v1/fannotes/{id}"
        const val MISSING_ID = 999_999L
        const val AWARD_ROLE_NAME = "첫 만남"
        val WS = Regex("\\s+")
        val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
        val TABLE = Regex("[a-z_]+")
        val FAN_NOTE_DELETE_SQL = arrayOf(
            "select fan_note", "select fan_note_page", "select fan_note_page",
            "delete fan_note_page", "delete fan_note_page", "delete fan_note"
        )
        val MOVE_DELETE_SQL = arrayOf(
            "select feed", "select board", "select board", "update board", "update feed", "select board", "delete board"
        )
        val DELETE_DELETE_SQL = arrayOf(
            "select feed", "select board", "select feed", "select feed", "select feed_image",
            "select like_feed_comment", "select feed_comment", "select like_feed", "select contest_participation",
            "select feed_tag", "update board", "delete feed", "delete board"
        )
    }
}
