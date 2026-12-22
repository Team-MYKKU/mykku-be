package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.GetFeedDetailQuery
import com.example.mykku.feed.application.port.input.GetFeedDetailUseCase
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetFeedDetailUseCaseImpl(
    private val feedRepository: FeedRepository,
    private val feedImageRepository: FeedImageRepository,
    private val feedTagRepository: FeedTagRepository,
    private val memberRepository: MemberRepository,
    private val feedDetailAssembler: FeedDetailAssembler,
    private val feedVisibilityGuard: FeedVisibilityGuard
) : GetFeedDetailUseCase {

    override fun execute(query: GetFeedDetailQuery): FeedDetailResult {
        val scope = query.scope.requireViewer()
        val feed = feedRepository.findByIdOrThrow(FeedId.of(query.feedId))
        val board = feedVisibilityGuard.requireVisibleBoard(feed, scope)

        val feedImages = feedImageRepository.findByFeedId(feed.requireId())
        val feedTags = feedTagRepository.findByFeedId(feed.requireId())

        return feedDetailAssembler.assemble(feed, board, feedImages, feedTags, query.memberPk) {
            feed.memberPk?.let { memberRepository.findById(MemberPk.of(it)) }
        }
    }
}
