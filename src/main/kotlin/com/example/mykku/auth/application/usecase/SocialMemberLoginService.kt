package com.example.mykku.auth.application.usecase

import com.example.mykku.auth.application.dto.FindOrCreateResult
import com.example.mykku.auth.application.dto.LoginResult
import com.example.mykku.auth.application.dto.OAuthMemberInfo
import com.example.mykku.auth.application.port.output.MemberAuthPort
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.member.domain.entity.Member
import org.slf4j.LoggerFactory
import org.springframework.dao.DataAccessException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate

@Service
class SocialMemberLoginService(
    private val memberAuthPort: MemberAuthPort,
    private val tokenProvider: TokenProvider,
    private val sessionObservationPort: SessionObservationPort,
    transactionManager: PlatformTransactionManager
) {

    private val log = LoggerFactory.getLogger(javaClass)

    private val newTransaction = TransactionTemplate(transactionManager).apply {
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
    }

    fun loginOrSignUp(memberInfo: OAuthMemberInfo): LoginResult {
        try {
            return newTransaction.execute { startSession(findOrSignUp(memberInfo), memberInfo) }
        } catch (lost: SignUpRaceLost) {
            return loginAsSignUpRaceLoser(memberInfo, lost.race)
        }
    }

    private fun findOrSignUp(memberInfo: OAuthMemberInfo): FindOrCreateResult {
        val existing = memberAuthPort.findBySocialAccount(memberInfo)
        if (existing != null) return FindOrCreateResult(existing, isExistingUser = true)
        return FindOrCreateResult(signUp(memberInfo), isExistingUser = false)
    }

    private fun signUp(memberInfo: OAuthMemberInfo): Member = try {
        memberAuthPort.signUp(memberInfo)
    } catch (failure: DataAccessException) {
        throw if (isSignUpRace(failure)) SignUpRaceLost(failure) else failure
    }

    private fun loginAsSignUpRaceLoser(memberInfo: OAuthMemberInfo, race: DataAccessException): LoginResult =
        newTransaction.execute { loginAsEarlierSignUp(memberInfo, race) } ?: throw race

    private fun loginAsEarlierSignUp(memberInfo: OAuthMemberInfo, race: DataAccessException): LoginResult? {
        val winner = memberAuthPort.findBySocialAccount(memberInfo) ?: return null
        log.info(SIGN_UP_RACE_LOST, winner.id.value, memberInfo.provider, race.javaClass.simpleName)
        return startSession(FindOrCreateResult(winner, isExistingUser = false), memberInfo)
    }

    private fun startSession(found: FindOrCreateResult, memberInfo: OAuthMemberInfo): LoginResult {
        val result = tokenProvider.createLoginResult(found.member, memberInfo.email, found.isExistingUser)
        sessionObservationPort.sessionStarted(found.member.id.value, result.accessToken, result.refreshToken)
        return result
    }

    private fun isSignUpRace(failure: DataAccessException): Boolean =
        failure is DataIntegrityViolationException || failure is PessimisticLockingFailureException

    private class SignUpRaceLost(val race: DataAccessException) : RuntimeException(race)

    private companion object {
        const val SIGN_UP_RACE_LOST = "같은 소셜 계정의 동시 첫 로그인에서 가입이 겹쳐 먼저 가입한 회원으로 로그인합니다: " +
            "memberPk={}, provider={}, cause={}"
    }
}
