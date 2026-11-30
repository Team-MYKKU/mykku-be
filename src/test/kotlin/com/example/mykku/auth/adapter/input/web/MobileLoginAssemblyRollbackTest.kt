package com.example.mykku.auth.adapter.input.web

import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.auth.adapter.output.persistence.JwtTokenProviderAdapter
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.auth.support.OauthProviderFixtures
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import javax.crypto.spec.SecretKeySpec

@DisplayName("모바일 로그인 - 토큰 조립 실패 시 신규 회원 생성과 FIRST_LOGIN이 함께 롤백된다")
class MobileLoginAssemblyRollbackTest : OauthLoginTestSupport() {

    @Autowired
    private lateinit var jwtTokenProviderAdapter: JwtTokenProviderAdapter

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "APPLE"])
    fun `토큰 서명이 실패하면 500 C402이고 회원·활동 횟수·칭호가 남지 않는다`(provider: SocialProvider) {
        roleJpaRepository.save(RoleJpaEntity(name = TitleThreshold.FIRST_MEETING.roleName, description = "첫 로그인"))
        val body = OauthProviderFixtures.upstreamBody(provider, SOCIAL_ID, "rollback@example.com")
        bindMockServer().expectUpstream(provider, withSuccess(body, MediaType.APPLICATION_JSON))

        val response = loginWithBrokenSigningKey(provider)

        assertThat(response.statusCode).isEqualTo(500)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
        assertThat(memberIds()).isEmpty()
        assertThat(memberActivityCountJpaRepository.findAll()).isEmpty()
        assertThat(memberRoleJpaRepository.findAll()).isEmpty()
    }

    private fun loginWithBrokenSigningKey(provider: SocialProvider): Response {
        val token = OauthProviderFixtures.loginToken(provider, SOCIAL_ID, "rollback@example.com")
        val signingKey = ReflectionTestUtils.getField(jwtTokenProviderAdapter, SECRET_KEY_FIELD)
        ReflectionTestUtils.setField(jwtTokenProviderAdapter, SECRET_KEY_FIELD, WEAK_KEY)
        return try {
            login(provider, token)
        } finally {
            ReflectionTestUtils.setField(jwtTokenProviderAdapter, SECRET_KEY_FIELD, signingKey)
        }
    }

    private companion object {
        const val SOCIAL_ID = "73001"
        const val SECRET_KEY_FIELD = "secretKey"
        val WEAK_KEY = SecretKeySpec(ByteArray(1), "HmacSHA256")
    }
}
