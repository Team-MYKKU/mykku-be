package com.example.mykku.feed.adapter.output.persistence.entity

import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.common.adapter.persistence.BaseJpaEntity
import com.example.mykku.feed.domain.entity.FeedTag
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table

@Entity
@Table(name = "feed_tag")
class FeedTagJpaEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feed_id")
    val feed: FeedJpaEntity,

    @Column(name = "title")
    var title: String
) : BaseJpaEntity() {

    companion object {
        fun fromDomain(feedTag: FeedTag, feed: FeedJpaEntity): FeedTagJpaEntity {
            return FeedTagJpaEntity(
                id = feedTag.id?.value,
                feed = feed,
                title = feedTag.title
            )
        }
    }

    fun toDomain(): FeedTag = FeedTag.reconstitute(
        id = requirePersistedId(id, "FeedTagJpaEntity"),
        title = title,
        feedId = requirePersistedId(feed.id, "FeedJpaEntity"),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
