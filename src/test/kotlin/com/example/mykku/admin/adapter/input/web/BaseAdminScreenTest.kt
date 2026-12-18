package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.report.adapter.output.persistence.entity.ReportJpaEntity
import com.example.mykku.report.adapter.output.persistence.repository.ReportJpaRepository
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import io.restassured.RestAssured
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime

abstract class BaseAdminScreenTest : BaseControllerTest() {

    @Value("\${spring.thymeleaf.prefix}")
    private lateinit var templatePrefix: String

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var reportJpaRepository: ReportJpaRepository

    @Autowired
    protected lateinit var noticeJpaRepository: NoticeJpaRepository

    protected fun templateSources(): Map<String, String> {
        val resolver = PathMatchingResourcePatternResolver()
        val root = resolver.getResource(templatePrefix).file.canonicalPath
        return resolver.getResources("${templatePrefix}admin/**/*.html")
            .associate { templateName(root, it.file.canonicalPath) to it.getContentAsString(StandardCharsets.UTF_8) }
    }

    protected fun screenSources(): Map<String, String> {
        return templateSources().filterKeys { !it.startsWith(LAYOUT_PREFIX) }
    }

    protected fun seedScreenPaths(): Map<String, String> {
        val ids = seedScreenIds()
        return SCREEN_PATHS.mapValues { (_, path) -> PATH_VARIABLE.replace(path) { ids.getValue(it.groupValues[1]) } }
    }

    protected fun renderScreen(sessionId: String, path: String): String {
        return RestAssured.given().sessionId(sessionId).redirects().follow(false)
            .`when`().get(path)
            .then().statusCode(200).contentType(HTML_UTF8)
            .extract().asString()
    }

    protected fun saveMember(memberId: String): MemberJpaEntity {
        return createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)
    }

    protected fun saveFeed(board: BoardJpaEntity, author: MemberJpaEntity, title: String): FeedJpaEntity {
        return feedJpaRepository.save(FeedJpaEntity(title = title, content = "본문", board = board, member = author))
    }

    protected fun saveContest(title: String): ContestJpaEntity {
        return contestJpaRepository.save(
            ContestJpaEntity(title = title, startedAt = STARTED_AT, expiredAt = EXPIRED_AT, thumbnailUrl = THUMBNAIL)
        )
    }

    protected fun saveEvent(title: String, type: EventType = EventType.GENERAL): EventJpaEntity {
        return eventJpaRepository.save(
            EventJpaEntity(
                title = title,
                startedAt = STARTED_AT,
                expiredAt = EXPIRED_AT,
                thumbnailUrl = THUMBNAIL,
                type = type
            )
        )
    }

    protected fun saveDailyMessage(date: LocalDate): DailyMessageJpaEntity {
        return dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담 $date", content = "내용", date = date))
    }

    protected fun saveFanNote(title: String): FanNoteJpaEntity {
        return fanNoteJpaRepository.save(FanNoteJpaEntity(title = title, productionDate = LocalDate.of(2026, 12, 1)))
    }

    protected fun saveFeedReport(reporter: MemberJpaEntity, feed: FeedJpaEntity): ReportJpaEntity {
        return reportJpaRepository.save(
            ReportJpaEntity(
                reporterPk = reporter.id,
                targetType = ReportTargetType.FEED,
                targetId = feed.id!!,
                targetMemberPk = feed.member?.id,
                reason = ReportReason.SPAM,
                status = ReportStatus.PENDING
            )
        )
    }

    protected fun saveNotice(
        title: String,
        status: NoticeStatus = NoticeStatus.PUBLISHED,
        publishedAt: LocalDateTime? = NOTICE_PUBLISHED_AT,
        pinned: Boolean = true,
        content: String = "공지 본문"
    ): NoticeJpaEntity {
        val notice = NoticeJpaEntity(
            title = title, content = content, status = status, isPinned = pinned, publishedAt = publishedAt,
            createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(notice)
    }

    private fun seedScreenIds(): Map<String, String> {
        val board = createAndSaveBoard(title = "화면 게시판")
        val feed = saveFeed(board, saveMember("screenauthor"), "화면 글")
        return mapOf(
            "boardId" to board.id!!,
            "feedId" to feed.id!!,
            "contestId" to saveContest("화면 콘테스트").id!!,
            "messageId" to saveDailyMessage(LocalDate.of(2026, 12, 1)).id!!,
            "eventId" to saveEvent("화면 응모 이벤트", EventType.ENTRY).id!!,
            "fanNoteId" to saveFanNote("화면 덕질 노트").id!!,
            "reportId" to saveFeedReport(saveMember("screenreporter"), feed).id!!,
            "noticeId" to saveNotice("화면 공지").id!!
        ).mapValues { it.value.toString() }
    }

    private fun templateName(root: String, path: String): String {
        check(path.startsWith(root + File.separator)) { "템플릿 루트 밖의 파일: $path" }
        return path.removePrefix(root + File.separator).replace(File.separatorChar, '/').removeSuffix(".html")
    }

    companion object {
        const val SCREEN_COUNT = 29
        const val HTML_UTF8 = "text/html;charset=UTF-8"
        private const val LAYOUT_PREFIX = "admin/layout/"
        private const val THUMBNAIL = "https://example.com/thumbnail.jpg"
        private val STARTED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 1, 0, 0)
        private val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 11, 15, 0, 0)
        val NOTICE_PUBLISHED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 10, 0, 0)
        private val PATH_VARIABLE = Regex("\\{(\\w+)}")
        val SCREEN_PATHS: Map<String, String> = mapOf(
            "admin/login" to "/admin/login",
            "admin/index" to "/admin",
            "admin/board/list" to "/admin/board",
            "admin/board/create" to "/admin/board/create",
            "admin/board/edit" to "/admin/board/{boardId}/edit",
            "admin/board/feeds" to "/admin/board/{boardId}/feeds",
            "admin/board/feed-detail" to "/admin/board/{boardId}/feeds/{feedId}",
            "admin/board/feed-form" to "/admin/board/{boardId}/feeds/new",
            "admin/contest/list" to "/admin/contest",
            "admin/contest/create" to "/admin/contest/create",
            "admin/contest/edit" to "/admin/contest/{contestId}/edit",
            "admin/contest/participants" to "/admin/contest/{contestId}/participants",
            "admin/dailymessage/list" to "/admin/dailymessage",
            "admin/dailymessage/create" to "/admin/dailymessage/create",
            "admin/dailymessage/edit" to "/admin/dailymessage/{messageId}/edit",
            "admin/event/list" to "/admin/event",
            "admin/event/create" to "/admin/event/create",
            "admin/event/edit" to "/admin/event/{eventId}/edit",
            "admin/event/entrants" to "/admin/event/{eventId}/entrants",
            "admin/event/winners" to "/admin/event/{eventId}/winners",
            "admin/fannote/list" to "/admin/fannote",
            "admin/fannote/create" to "/admin/fannote/create",
            "admin/fannote/edit" to "/admin/fannote/{fanNoteId}/edit",
            "admin/member/list" to "/admin/member",
            "admin/notice/list" to "/admin/notice",
            "admin/notice/create" to "/admin/notice/create",
            "admin/notice/edit" to "/admin/notice/{noticeId}/edit",
            "admin/report/list" to "/admin/report",
            "admin/report/detail" to "/admin/report/{reportId}"
        )
    }
}
