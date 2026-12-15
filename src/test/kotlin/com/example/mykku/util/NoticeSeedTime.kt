package com.example.mykku.util

import java.time.LocalDateTime

/** 테스트가 notice 행을 JPA 엔티티로 직접 넣을 때 쓰는 작성·수정 시각(KST 값, 마이크로초). */
object NoticeSeedTime {
    val SEED_TIME: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0, 0, 1_000)
}
