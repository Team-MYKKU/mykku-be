package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.feed.PageWindow
import com.example.mykku.admin.service.AdminOfficialAccount
import com.example.mykku.board.application.dto.GetBoardQuery
import com.example.mykku.board.application.port.input.GetBoardUseCase
import com.example.mykku.common.util.PageableValidator
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery
import com.example.mykku.feed.application.dto.ListAdminBoardFeedsQuery
import com.example.mykku.feed.application.port.input.GetAdminBoardFeedUseCase
import com.example.mykku.feed.application.port.input.GetAdminFeedEditFormUseCase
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
    private val getAdminBoardFeedUseCase: GetAdminBoardFeedUseCase,
    private val getAdminFeedEditFormUseCase: GetAdminFeedEditFormUseCase,
    private val getBoardUseCase: GetBoardUseCase,
    private val adminOfficialAccount: AdminOfficialAccount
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
        val feed = getAdminBoardFeedUseCase.execute(GetAdminBoardFeedQuery(boardId, feedId))
        val officialAccount = adminOfficialAccount.status()
        model.addAttribute("feed", feed)
        model.addAttribute("officialAccount", officialAccount)
        model.addAttribute("officialFeed", officialAccount.isAuthorOf(feed.authorPk))
        return "admin/board/feed-detail"
    }

    @GetMapping("/new")
    fun createFormPage(@PathVariable boardId: Long, model: Model): String {
        model.addAttribute("board", getBoardUseCase.execute(GetBoardQuery(boardId)))
        model.addAttribute("officialAccount", adminOfficialAccount.status())
        model.addAttribute("mode", FORM_MODE_CREATE)
        return FEED_FORM
    }

    @GetMapping("/{feedId}/edit")
    fun editFormPage(@PathVariable boardId: Long, @PathVariable feedId: Long, model: Model): String {
        val feed = getAdminFeedEditFormUseCase.execute(GetAdminBoardFeedQuery(boardId, feedId))
        val officialAccount = adminOfficialAccount.status()
        model.addAttribute("board", feed.board)
        model.addAttribute("feed", feed)
        model.addAttribute("officialAccount", officialAccount)
        model.addAttribute("officialFeed", officialAccount.isAuthorOf(feed.authorPk))
        model.addAttribute("mode", FORM_MODE_EDIT)
        return FEED_FORM
    }

    companion object {
        const val FEED_FORM = "admin/board/feed-form"
        const val FORM_MODE_CREATE = "create"
        const val FORM_MODE_EDIT = "edit"
    }
}
