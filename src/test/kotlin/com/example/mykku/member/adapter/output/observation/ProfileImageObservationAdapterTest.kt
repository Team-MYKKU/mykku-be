package com.example.mykku.member.adapter.output.observation

import ch.qos.logback.classic.Level
import com.example.mykku.config.S3Properties
import com.example.mykku.image.ImageDeleteHostProperties
import com.example.mykku.image.OwnImageHosts
import com.example.mykku.util.LogCapture
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.support.StaticListableBeanFactory
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.AbstractPlatformTransactionManager
import org.springframework.transaction.support.DefaultTransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities

@DisplayName("프로필 이미지 관측 - 저장 뒤 분류 지표·외부 호스트 WARN, 교체·탈퇴로 끊긴 자사 URL INFO, 예외는 삼킨다 (SEC-19·BUG-30)")
class ProfileImageObservationAdapterTest {

    private val registry = SimpleMeterRegistry()
    private val classifier = ProfileImageHostClassifier(
        ownHosts("cdn.mykku.test")
    )
    private val adapter = ProfileImageObservationAdapter(classifier, providerOf(registry))

    @Test
    fun `저장한 프로필 이미지를 분류값 태그로만 세고 호스트·URL은 태그에 넣지 않는다`() {
        adapter.profileImageSaved(1, null, SELF_URL)
        adapter.profileImageSaved(2, null, "https://lh3.googleusercontent.com/a/abc")
        adapter.profileImageSaved(3, null, OTHER_URL)
        adapter.profileImageSaved(4, null, "")

        val counters = registry.find(ProfileImageObservationAdapter.SAVED_METRIC).counters()
        assertThat(counters.associate { it.id.getTag("host") to it.count() })
            .isEqualTo(mapOf("self" to 1.0, "social_cdn" to 1.0, "other" to 1.0))
        assertThat(counters.flatMap { it.id.tags }.map { it.key }).containsOnly("host")
    }

    @Test
    fun `자사가 아닌 호스트를 저장하면 분류와 호스트만 WARN으로 남기고 경로·질의는 남기지 않는다`() {
        val warnings = LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            adapter.profileImageSaved(7, null, "$OTHER_URL?token=secret")
            adapter.profileImageSaved(8, null, SELF_URL)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(
            "자사 호스트가 아닌 프로필 이미지 URL을 저장했습니다: memberPk=7, category=OTHER, host=example.com"
        )
    }

    @Test
    fun `자사 업로드 이미지를 다른 값으로 바꾸면 끊긴 이전 URL을 INFO로 남기고 외부 이전 값이나 같은 값은 남기지 않는다`() {
        val infos = LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            adapter.profileImageSaved(1, SELF_URL, OTHER_URL)
            adapter.profileImageSaved(2, OTHER_URL, SELF_URL)
            adapter.profileImageSaved(3, SELF_URL, SELF_URL)
            logs.messages(Level.INFO)
        }

        assertThat(infos).containsExactly("프로필 이미지 교체로 끊긴 업로드 이미지는 지우지 않습니다: memberPk=1, previous=$SELF_URL")
    }

    @Test
    fun `탈퇴 회원의 자사 업로드 프로필 이미지만 INFO로 남긴다`() {
        val infos = LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            adapter.memberWithdrawn(1, SELF_URL)
            adapter.memberWithdrawn(2, OTHER_URL)
            adapter.memberWithdrawn(3, "")
            logs.messages(Level.INFO)
        }

        assertThat(infos).containsExactly("탈퇴 회원의 업로드 프로필 이미지는 지우지 않습니다: memberPk=1, profileImage=$SELF_URL")
    }

    @Test
    fun `교체·탈퇴 INFO는 자사 URL에서 사용자 정보·서명 질의·프래그먼트를 빼고 스킴·호스트·경로만 남긴다`() {
        val logs = LogCapture(ProfileImageObservationAdapter::class.java).use { capture ->
            adapter.profileImageSaved(1, SECRET_SELF_URL, OTHER_URL)
            adapter.memberWithdrawn(2, SECRET_SELF_URL)
            adapter.profileImageSaved(3, null, "https://user:pa55@example.com/p.png?sig=x#f")
            capture.messages(Level.INFO) + capture.messages(Level.WARN)
        }

        assertThat(logs).containsExactly(
            "프로필 이미지 교체로 끊긴 업로드 이미지는 지우지 않습니다: memberPk=1, previous=$SELF_URL",
            "탈퇴 회원의 업로드 프로필 이미지는 지우지 않습니다: memberPk=2, profileImage=$SELF_URL",
            "자사 호스트가 아닌 프로필 이미지 URL을 저장했습니다: memberPk=1, category=OTHER, host=example.com",
            "자사 호스트가 아닌 프로필 이미지 URL을 저장했습니다: memberPk=3, category=OTHER, host=example.com"
        )
        assertThat(logs.joinToString()).doesNotContain("pa55", "Signature", "Credential", "sig=", "#")
    }

    @Test
    fun `지표 등록이 실패해도 예외를 밖으로 내지 않고 WARN 한 줄로 건너뛴다`() {
        val failing = mock<MeterRegistry> {
            on { counter(any(), any<String>(), any<String>()) } doThrow IllegalStateException("지표 오류")
        }
        val broken = ProfileImageObservationAdapter(classifier, providerOf(failing))

        val warnings = LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            assertDoesNotThrow { broken.profileImageSaved(9, null, SELF_URL) }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("프로필 이미지 관측을 건너뜁니다: memberPk=9, error=java.lang.IllegalStateException")
    }

    @Test
    fun `트랜잭션 안에서 부르면 커밋된 뒤에만 세고 남기며 롤백되면 아무것도 남기지 않는다`() {
        val rolledBack = observedWithin(rollback = true)
        val countedAfterRollback = savedCount()
        val committed = observedWithin(rollback = false)

        assertThat(rolledBack).isEmpty()
        assertThat(countedAfterRollback).isZero()
        assertThat(committed).hasSize(3)
        assertThat(savedCount()).isEqualTo(1.0)
    }

    @Test
    fun `지표 저장소가 없으면 세지 않고 로그만 남긴다`() {
        val noRegistry = StaticListableBeanFactory().getBeanProvider(MeterRegistry::class.java)
        val withoutRegistry = ProfileImageObservationAdapter(classifier, noRegistry)

        assertDoesNotThrow { withoutRegistry.profileImageSaved(1, null, OTHER_URL) }
    }

    private fun observedWithin(rollback: Boolean): List<String> =
        LogCapture(ProfileImageObservationAdapter::class.java).use { logs ->
            TransactionTemplate(NoOpTransactionManager()).executeWithoutResult { status ->
                adapter.profileImageSaved(1, SELF_URL, OTHER_URL)
                adapter.memberWithdrawn(2, SELF_URL)
                if (rollback) status.setRollbackOnly()
            }
            logs.messages(Level.WARN) + logs.messages(Level.INFO)
        }

    private fun savedCount(): Double =
        registry.find(ProfileImageObservationAdapter.SAVED_METRIC).counters().sumOf { it.count() }

    private fun providerOf(registry: MeterRegistry): ObjectProvider<MeterRegistry> =
        StaticListableBeanFactory(mapOf("meterRegistry" to registry)).getBeanProvider(MeterRegistry::class.java)

    private fun ownHosts(cloudfrontDomain: String, vararg extraHosts: String) = OwnImageHosts(
        S3Properties(region = "ap-northeast-2", bucketName = "mykku-bucket", cloudfrontDomain = cloudfrontDomain),
        ImageDeleteHostProperties().apply { this.extraHosts = extraHosts.toList() },
        mock<S3Client>().also { whenever(it.utilities()).thenReturn(PINNED) }
    )

    private class NoOpTransactionManager : AbstractPlatformTransactionManager() {
        override fun doGetTransaction(): Any = Any()

        override fun doBegin(transaction: Any, definition: TransactionDefinition) {}

        override fun doCommit(status: DefaultTransactionStatus) {}

        override fun doRollback(status: DefaultTransactionStatus) {}
    }

    private companion object {
        val PINNED: S3Utilities =
            S3Utilities.builder().region(Region.AP_NORTHEAST_2).fipsEnabled(false).dualstackEnabled(false).build()
        const val SELF_URL = "https://cdn.mykku.test/profile-images/a.png"
        const val SECRET_SELF_URL =
            "https://user:pa55@cdn.mykku.test/profile-images/a.png?X-Amz-Credential=k&X-Amz-Signature=s#frag"
        const val OTHER_URL = "https://example.com/profile.png"
    }
}
