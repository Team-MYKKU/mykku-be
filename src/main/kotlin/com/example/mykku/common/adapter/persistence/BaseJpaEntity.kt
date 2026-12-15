package com.example.mykku.common.adapter.persistence

import com.example.mykku.common.time.DomainClock
import jakarta.persistence.Column
import jakarta.persistence.EntityListeners
import jakarta.persistence.MappedSuperclass
import java.time.LocalDateTime
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener

@EntityListeners(AuditingEntityListener::class)
@MappedSuperclass
abstract class BaseJpaEntity {
    @CreatedDate
    @Column(updatable = false)
    var createdAt: LocalDateTime = DomainClock.now()
        protected set

    @LastModifiedDate
    var updatedAt: LocalDateTime = DomainClock.now()
        protected set
}
