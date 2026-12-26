package com.example.mykku.board.adapter.output.persistence.entity

import com.example.mykku.board.domain.entity.Board
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.domain.vo.ContentVisibility
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "board")
class BoardJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "title")
    var title: String,

    @Column(name = "logo")
    var logo: String,

    @Column(name = "display_order", nullable = false, updatable = false)
    val displayOrder: Int = 0,

    @Column(name = "pinned_feed_id", insertable = false, updatable = false)
    val pinnedFeedId: Long? = null,

    @Column(name = "visibility", length = 20, nullable = false, updatable = false)
    @Enumerated(EnumType.STRING)
    val visibility: ContentVisibility = ContentVisibility.PUBLIC
) : BaseJpaEntity() {

    fun toDomain(): Board = Board.reconstitute(
        id = BoardId.of(requirePersistedId(id, "BoardJpaEntity")),
        title = title,
        logo = logo,
        createdAt = createdAt,
        updatedAt = updatedAt,
        displayOrder = displayOrder,
        pinnedFeedId = pinnedFeedId,
        visibility = visibility
    )

    fun updateFromDomain(board: Board) {
        this.title = board.title
        this.logo = board.logo
    }

    companion object {
        fun fromDomain(board: Board): BoardJpaEntity = BoardJpaEntity(
            id = if (board.id.value == 0L) null else board.id.value,
            title = board.title,
            logo = board.logo,
            displayOrder = board.displayOrder,
            visibility = board.visibility
        )
    }
}
