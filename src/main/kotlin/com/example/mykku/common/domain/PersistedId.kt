package com.example.mykku.common.domain

/**
 * 저장·조회된 객체의 id를 꺼낸다. id가 없으면 BaseException이 아닌 IllegalStateException을 던진다.
 * 전역 핸들러에서 지금의 `!!`(NullPointerException)와 같은 500 C402가 된다.
 */
fun <T : Any> requirePersistedId(id: T?, owner: String): T =
    id ?: throw IllegalStateException("저장되지 않은 $owner 의 id를 읽었습니다")
