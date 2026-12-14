package com.example.mykku.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.auditing.DateTimeProvider
import java.time.Clock
import java.time.LocalDateTime
import java.util.Optional

/**
 * JPA 감사(@CreatedDate·@LastModifiedDate)가 Clock 빈을 읽게 한다.
 * 호출마다 LocalDateTime.now(clock)을 그대로 돌려준다(절삭·캐시 없음). 기본 공급자와 같은 값이다.
 */
@Configuration
class AuditingConfig {

    @Bean
    fun auditingDateTimeProvider(clock: Clock): DateTimeProvider =
        DateTimeProvider { Optional.of(LocalDateTime.now(clock)) }
}
