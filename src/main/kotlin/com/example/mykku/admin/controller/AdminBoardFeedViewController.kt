package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.PageWindow
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.dto.ListAdminBoardFeedsQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.input.ListAdminBoardFeedsUseCase
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.time.LocalDateTime

@Controller
@RequestMapping("/admin/board/{boardId}/feeds")
class AdminBoardFeedViewController(
    private val listAdminBoardFeedsUseCase: ListAdminBoardFeedsUseCase,
    private val getAdminBoardFeedUseCase: GetAdminBoardFeedUseCase
) {

    @GetMapping
    fun listPage(
        @PathVariable boardId: Long,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @RequestParam(required = false)
        @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss", fallbackPatterns = ["yyyy-MM-dd'T'HH:mm"])
        createdBefore: LocalDateTime?,
        @RequestParam(required = false) keyword: String?,
        model: Model
    ): String {
        val filter = BoardFeedFilter.of(createdBefore, keyword)
        val query = ListAdminBoardFeedsQuery(boardId, filter, PageableValidator.validateAndCreate(page, size))
        val feeds = listAdminBoardFeedsUseCase.execute(query)
        model.addAttribute("feeds", feeds)
        model.addAttribute("pageWindow", PageWindow.around(feeds.page, feeds.totalPages))
        model.addAttribute("createdBefore", createdBefore?.toString().orEmpty())
        model.addAttribute("keyword", keyword?.trim().orEmpty())
        return "admin/board/feeds"
    }

    @GetMapping("/{feedId}")
    fun detailPage(@PathVariable boardId: Long, @PathVariable feedId: Long, model: Model): String {
        model.addAttribute("feed", getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(boardId, feedId)))
        return "admin/board/feed-detail"
    }
}
