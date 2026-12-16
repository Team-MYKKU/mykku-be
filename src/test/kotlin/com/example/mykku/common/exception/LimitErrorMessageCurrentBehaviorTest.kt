package com.example.mykku.common.exception

import com.example.mykku.admin.dto.feed.OfficialFeedLimits
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.report.exception.ReportErrorCode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("한도 상수를 보간하는 에러 메시지 현재 동작")
class LimitErrorMessageCurrentBehaviorTest {

    @Test
    @DisplayName("한도를 보간하는 에러 코드 17개의 code·status·message는 지금 문자열 그대로다")
    fun `한도 보간 에러 메시지`() {
        val actual = limitErrorCodes().map { "${it.code}|${it.status.value()}|${it.message}" }

        assertThat(actual).containsExactlyElementsOf(EXPECTED_ERROR_MESSAGES)
    }

    @Test
    @DisplayName("공식 피드 요청의 내용·태그 검증 메시지는 피드 한도 그대로다")
    fun `공식 피드 요청 검증 메시지`() {
        assertThat(OfficialFeedLimits.CONTENT_SIZE_MESSAGE).isEqualTo("내용은 1000자 이하여야 합니다")
        assertThat(OfficialFeedLimits.TAG_COUNT_MESSAGE).isEqualTo("태그는 7개 이하여야 합니다")
    }

    private fun limitErrorCodes(): List<DomainErrorCode> = listOf(
        BlockErrorCode.KEYWORD_TOO_LONG,
        BlockErrorCode.KEYWORD_LIMIT_EXCEEDED,
        ContestErrorCode.CONTEST_IMAGE_LIMIT_EXCEEDED,
        ContestErrorCode.CONTEST_TAG_LIMIT_EXCEEDED,
        ContestErrorCode.TAG_TITLE_TOO_LONG,
        DailyMessageErrorCode.DAILY_MESSAGE_CONTENT_TOO_LONG,
        DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_CONTENT_TOO_LONG,
        EventErrorCode.EVENT_IMAGE_LIMIT_EXCEEDED,
        FeedErrorCode.FEED_CONTENT_TOO_LONG,
        FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED,
        FeedErrorCode.FEED_TAG_LIMIT_EXCEEDED,
        FeedErrorCode.FEED_COMMENT_CONTENT_TOO_LONG,
        FeedErrorCode.TAG_TITLE_TOO_LONG,
        FeedErrorCode.SEARCH_KEYWORD_TOO_LONG,
        MemberErrorCode.MEMBER_NICKNAME_TOO_LONG,
        MemberErrorCode.MEMBER_ID_TOO_LONG,
        ReportErrorCode.REPORT_DETAIL_TOO_LONG
    )

    private companion object {
        val EXPECTED_ERROR_MESSAGES = listOf(
            "BL102|400|키워드는 50자 이하여야 합니다",
            "BL104|400|키워드는 최대 100개까지 등록할 수 있습니다",
            "CN101|400|콘테스트 이미지는 10개 이하여야 합니다",
            "CN102|400|콘테스트 태그는 7개 이하여야 합니다",
            "CN104|400|태그는 20자 이하여야 합니다",
            "DM101|400|일상 메시지 내용은 42자 이하여야 합니다",
            "DM102|400|일상 메시지 댓글은 1000자 이하여야 합니다",
            "EV101|400|이벤트 이미지는 최대 10개까지 등록할 수 있습니다",
            "FD101|400|피드 내용은 1000자 이하여야 합니다",
            "FD102|400|피드 이미지는 10개 이하여야 합니다",
            "FD104|400|피드 태그는 7개 이하여야 합니다",
            "FD105|400|피드 댓글은 1000자 이하여야 합니다",
            "FD106|400|태그는 20자 이하여야 합니다",
            "FD110|400|검색어는 50자 이하여야 합니다",
            "MB101|400|닉네임은 10자 이하여야 합니다",
            "MB104|400|아이디는 16자 이하여야 합니다",
            "RP103|400|상세 내용은 500자 이하여야 합니다"
        )
    }
}
