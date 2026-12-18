package com.example.mykku.report.adapter.input.web

import com.example.mykku.report.domain.vo.ReportTargetType

data class ReportTargetTypeDoc(val request: String, val response: String)

object ReportTargetTypeDocs {

    val BY_TYPE: Map<ReportTargetType, ReportTargetTypeDoc> = mapOf(
        ReportTargetType.FEED to ReportTargetTypeDoc(request = "피드 게시글(콘테스트 참여작 포함)", response = "피드 게시글"),
        ReportTargetType.FEED_COMMENT to ReportTargetTypeDoc(request = "피드 댓글 또는 답글", response = "피드 댓글/답글"),
        ReportTargetType.DAILY_MESSAGE_COMMENT to ReportTargetTypeDoc(
            request = "하루 덕담 댓글 또는 답글",
            response = "하루 덕담 댓글/답글"
        )
    )

    fun joinEntries(text: (ReportTargetTypeDoc) -> String): String =
        ReportTargetType.entries.joinToString { "${it.name}: ${text(BY_TYPE.getValue(it))}" }
}
