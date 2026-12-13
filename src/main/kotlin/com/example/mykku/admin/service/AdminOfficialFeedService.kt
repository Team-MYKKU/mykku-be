package com.example.mykku.admin.service

import com.example.mykku.admin.dto.feed.OfficialFeedCreateRequest
import com.example.mykku.admin.dto.feed.OfficialFeedUpdateRequest
import com.example.mykku.feed.application.dto.CreateFeedResult
import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.port.input.CreateFeedUseCase
import com.example.mykku.feed.application.port.input.UpdateFeedUseCase
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.exception.FeedException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile

@Service
class AdminOfficialFeedService(
    private val adminOfficialAccount: AdminOfficialAccount,
    private val createFeedUseCase: CreateFeedUseCase,
    private val updateFeedUseCase: UpdateFeedUseCase
) {

    fun create(boardId: Long, request: OfficialFeedCreateRequest, images: List<MultipartFile>): CreateFeedResult {
        val member = adminOfficialAccount.requireMember()
        if (images.size > Feed.IMAGE_MAX_COUNT) throw FeedException.feedImageLimitExceeded()
        val result = createFeedUseCase.execute(request.toCommand(boardId, member, images), member)
        log.info("admin create official feed id={}, boardId={}, memberPk={}", result.id, boardId, member.id.value)
        return result
    }

    fun update(feedId: Long, request: OfficialFeedUpdateRequest, images: List<MultipartFile>): FeedDetailResult {
        val member = adminOfficialAccount.requireMember()
        val result = updateFeedUseCase.execute(request.toCommand(feedId, member, images), member)
        log.info("admin update official feed id={}, memberPk={}", feedId, member.id.value)
        return result
    }

    companion object {
        private val log = LoggerFactory.getLogger(AdminOfficialFeedService::class.java)
    }
}
