package com.example.mykku.member.adapter.output.observation

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.member.application.port.output.ProfileImageObservationPort
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component

@Component
class ProfileImageObservationAdapter(
    private val classifier: ProfileImageHostClassifier,
    private val meterRegistry: ObjectProvider<MeterRegistry>
) : ProfileImageObservationPort {

    override fun profileImageSaved(memberPk: Long, previous: String?, saved: String) {
        afterCommitQuietly(memberPk) { observeSaved(memberPk, previous, saved) }
    }

    override fun memberWithdrawn(memberPk: Long, profileImage: String?) {
        afterCommitQuietly(memberPk) { observeWithdrawn(memberPk, profileImage) }
    }

    private fun afterCommitQuietly(memberPk: Long, observation: () -> Unit) {
        runCatching { AfterCommit.run { quietly(memberPk, observation) } }.onFailure { warnSkipped(memberPk, it) }
    }

    private fun quietly(memberPk: Long, observation: () -> Unit) {
        runCatching(observation).onFailure { warnSkipped(memberPk, it) }
    }

    private fun warnSkipped(memberPk: Long, failure: Throwable) {
        log.warn(OBSERVATION_FAILED, memberPk, failure.javaClass.name)
    }

    private fun observeSaved(memberPk: Long, previous: String?, saved: String) {
        if (saved.isNotBlank()) countSaved(memberPk, saved)
        if (previous.isNullOrBlank() || previous == saved) return
        if (isSelf(previous)) log.info(REPLACED_KEPT, memberPk, classifier.loggableUrlOf(previous))
    }

    private fun countSaved(memberPk: Long, saved: String) {
        val category = classifier.classify(saved)
        meterRegistry.ifAvailable { it.counter(SAVED_METRIC, HOST_TAG, category.tag).increment() }
        if (category == ProfileImageHostCategory.SELF) return
        log.warn(EXTERNAL_SAVED, memberPk, category, classifier.hostOf(saved))
    }

    private fun observeWithdrawn(memberPk: Long, profileImage: String?) {
        if (profileImage.isNullOrBlank() || !isSelf(profileImage)) return
        log.info(WITHDRAWN_KEPT, memberPk, classifier.loggableUrlOf(profileImage))
    }

    private fun isSelf(url: String): Boolean = classifier.classify(url) == ProfileImageHostCategory.SELF

    companion object {
        private val log = LoggerFactory.getLogger(ProfileImageObservationAdapter::class.java)
        const val SAVED_METRIC = "mykku.member.profile.image.saved"
        const val HOST_TAG = "host"
        const val EXTERNAL_SAVED = "자사 호스트가 아닌 프로필 이미지 URL을 저장했습니다: memberPk={}, category={}, host={}"
        const val REPLACED_KEPT = "프로필 이미지 교체로 끊긴 업로드 이미지는 지우지 않습니다: memberPk={}, previous={}"
        const val WITHDRAWN_KEPT = "탈퇴 회원의 업로드 프로필 이미지는 지우지 않습니다: memberPk={}, profileImage={}"
        const val OBSERVATION_FAILED = "프로필 이미지 관측을 건너뜁니다: memberPk={}, error={}"
    }
}
