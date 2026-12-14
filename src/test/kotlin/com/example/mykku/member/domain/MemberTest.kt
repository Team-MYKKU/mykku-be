package com.example.mykku.member.domain

import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import java.time.LocalDateTime
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("Member 도메인 엔티티 테스트")
class MemberTest {

    @Nested
    @DisplayName("createEmailMember 메서드")
    inner class CreateEmailMember {

        @Test
        @DisplayName("정상적으로 이메일 회원을 생성한다")
        fun `이메일 회원 생성 - 정상 케이스`() {
            val member = Member.createEmailMember(
                email = "test@example.com",
                password = "encodedPassword"
            )

            assertThat(member.id.value).isEqualTo(0L)
            assertThat(member.memberId).isNull()
            assertThat(member.email).isEqualTo("test@example.com")
            assertThat(member.nickname).isNull()
            assertThat(member.provider).isEqualTo(SocialProvider.EMAIL)
        }

        @Test
        @DisplayName("이메일 회원 생성시 emailVerified가 false이다")
        fun `이메일 회원 생성 - 이메일 미인증 상태`() {
            val member = Member.createEmailMember(email = "test@example.com", password = "encodedPassword")

            assertThat(member.emailVerified).isFalse()
        }

        @Test
        @DisplayName("이메일 회원 생성시 socialId가 null이다")
        fun `이메일 회원 생성 - socialId null`() {
            val member = Member.createEmailMember(email = "test@example.com", password = "encodedPassword")

            assertThat(member.socialId).isNull()
        }

        @Test
        @DisplayName("이메일 회원 생성시 createdAt과 updatedAt이 설정된다")
        fun `이메일 회원 생성 - 시간 설정 검증`() {
            val before = LocalDateTime.now()
            val member = Member.createEmailMember(email = "test@example.com", password = "encodedPassword")
            val after = LocalDateTime.now()

            assertThat(member.createdAt).isBetween(before, after)
            assertThat(member.updatedAt).isEqualTo(member.createdAt)
        }
    }

    @Nested
    @DisplayName("createSocialMember 메서드")
    inner class CreateSocialMember {

        @Test
        @DisplayName("정상적으로 소셜 회원을 생성한다")
        fun `소셜 회원 생성 - 정상 케이스`() {
            val member = Member.createSocialMember(
                profileImage = "https://example.com/profile.jpg",
                provider = SocialProvider.KAKAO,
                socialId = "kakao-12345",
                email = "kakao@example.com"
            )

            assertThat(member.provider).isEqualTo(SocialProvider.KAKAO)
            assertThat(member.socialId).isEqualTo("kakao-12345")
        }

        @Test
        @DisplayName("소셜 회원 생성시 emailVerified가 true이다")
        fun `소셜 회원 생성 - 이메일 인증 상태`() {
            val member = createSocialMember()

            assertThat(member.emailVerified).isTrue()
        }

        @Test
        @DisplayName("소셜 회원 생성시 password가 null이다")
        fun `소셜 회원 생성 - password null`() {
            val member = createSocialMember()

            assertThat(member.password).isNull()
        }
    }

    @Nested
    @DisplayName("validateMemberId 메서드")
    inner class ValidateMemberId {

        @Test
        @DisplayName("아이디가 빈 문자열이면 예외가 발생한다")
        fun `아이디 검증 - 빈 문자열`() {
            val exception = assertThrows<MemberException> {
                Member.validateMemberId("")
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_ID_EMPTY)
        }

        @Test
        @DisplayName("아이디가 공백만 있으면 예외가 발생한다")
        fun `아이디 검증 - 공백만`() {
            val exception = assertThrows<MemberException> {
                Member.validateMemberId("   ")
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_ID_EMPTY)
        }

        @Test
        @DisplayName("아이디가 16자를 초과하면 예외가 발생한다")
        fun `아이디 검증 - 길이 초과`() {
            val longMemberId = "a".repeat(Member.MEMBER_ID_MAX_LENGTH + 1)

            val exception = assertThrows<MemberException> {
                Member.validateMemberId(longMemberId)
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_ID_TOO_LONG)
        }

        @Test
        @DisplayName("아이디가 정확히 16자일 때는 통과한다")
        fun `아이디 검증 - 길이 경계값`() {
            val exactMemberId = "a".repeat(Member.MEMBER_ID_MAX_LENGTH)

            Member.validateMemberId(exactMemberId)
        }

        @Test
        @DisplayName("아이디에 특수문자가 포함되면 예외가 발생한다")
        fun `아이디 검증 - 특수문자 포함`() {
            val exception = assertThrows<MemberException> {
                Member.validateMemberId("test@user")
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_ID_INVALID_FORMAT)
        }

        @Test
        @DisplayName("아이디에 한글이 포함되면 예외가 발생한다")
        fun `아이디 검증 - 한글 포함`() {
            val exception = assertThrows<MemberException> {
                Member.validateMemberId("테스트user")
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_ID_INVALID_FORMAT)
        }

        @Test
        @DisplayName("영문과 숫자로만 구성된 아이디는 통과한다")
        fun `아이디 검증 - 정상 케이스`() {
            Member.validateMemberId("testUser123")
        }
    }

    @Nested
    @DisplayName("setupProfile 메서드")
    inner class SetupProfile {

        @Test
        @DisplayName("정상적으로 프로필을 설정한다")
        fun `프로필 설정 - 정상 케이스`() {
            val member = createSocialMember()
            assertThat(member.memberId).isNull()
            assertThat(member.nickname).isNull()

            member.setupProfile("newuser1", "새닉네임")

            assertThat(member.memberId).isEqualTo("newuser1")
            assertThat(member.nickname).isEqualTo("새닉네임")
        }

        @Test
        @DisplayName("프로필 설정 후 isProfileComplete가 true이다")
        fun `프로필 설정 후 isProfileComplete가 true`() {
            val member = createSocialMember()
            assertThat(member.isProfileComplete).isFalse()

            member.setupProfile("newuser1", "새닉네임")

            assertThat(member.isProfileComplete).isTrue()
        }

        @Test
        @DisplayName("프로필 설정시 updatedAt이 갱신된다")
        fun `프로필 설정 - 시간 갱신`() {
            val member = pastSocialMember()
            val before = LocalDateTime.now()

            member.setupProfile("newuser1", "새닉네임")

            assertThat(member.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(member.createdAt).isEqualTo(PAST)
        }
    }

    @Nested
    @DisplayName("isProfileComplete 프로퍼티")
    inner class IsProfileComplete {

        @Test
        @DisplayName("memberId와 nickname이 모두 있으면 true")
        fun `프로필 완료 - true`() {
            val member = Member.reconstitute(
                id = 1L,
                memberId = "testuser1",
                nickname = "테스트닉네임",
                roleId = null,
                profileImage = "",
                provider = SocialProvider.EMAIL,
                socialId = null,
                email = "test@example.com",
                password = "encodedPassword",
                emailVerified = false,
                createdAt = LocalDateTime.now(),
                updatedAt = LocalDateTime.now()
            )

            assertThat(member.isProfileComplete).isTrue()
        }

        @Test
        @DisplayName("memberId 또는 nickname이 null이면 false")
        fun `프로필 미완료 - false`() {
            val member = createSocialMember()

            assertThat(member.memberId).isNull()
            assertThat(member.nickname).isNull()
            assertThat(member.isProfileComplete).isFalse()
        }

        @ParameterizedTest(name = "{displayName} [memberId={0}, nickname={1} → {2}]")
        @CsvSource("user1, 닉네임, true", "user1, , false", ", 닉네임, false", ", , false")
        @DisplayName("값만으로 판정하는 규칙도 아이디와 닉네임이 모두 있을 때만 true다(추첨 대상 판정이 쓴다)")
        fun `프로필 완료 규칙 - 값으로 판정`(memberId: String?, nickname: String?, expected: Boolean) {
            assertThat(Member.isProfileComplete(memberId, nickname)).isEqualTo(expected)
        }
    }

    @Nested
    @DisplayName("requireProfileCompleted 메서드")
    inner class RequireProfileCompleted {

        @Test
        @DisplayName("memberId와 nickname이 모두 있으면 예외가 발생하지 않는다")
        fun `프로필 완성 검증 - 정상 케이스`() {
            val member = createMemberWith(memberId = "testuser1", nickname = "테스트닉네임")

            member.requireProfileCompleted()
        }

        @Test
        @DisplayName("memberId가 null이면 예외가 발생한다")
        fun `프로필 완성 검증 - memberId null`() {
            val member = createMemberWith(memberId = null, nickname = "테스트닉네임")

            val exception = assertThrows<MemberException> {
                member.requireProfileCompleted()
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        }

        @Test
        @DisplayName("nickname이 null이면 예외가 발생한다")
        fun `프로필 완성 검증 - nickname null`() {
            val member = createMemberWith(memberId = "testuser1", nickname = null)

            val exception = assertThrows<MemberException> {
                member.requireProfileCompleted()
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        }

        @Test
        @DisplayName("memberId와 nickname이 모두 null이면 예외가 발생한다")
        fun `프로필 완성 검증 - 모두 null`() {
            val member = createSocialMember()

            val exception = assertThrows<MemberException> {
                member.requireProfileCompleted()
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        }

        @Test
        @DisplayName("프로필 설정을 완료하면 예외가 발생하지 않는다")
        fun `프로필 완성 검증 - 프로필 설정 후 통과`() {
            val member = createSocialMember()

            member.setupProfile("newuser1", "새닉네임")

            member.requireProfileCompleted()
        }
    }

    @Nested
    @DisplayName("닉네임 검증")
    inner class NicknameValidation {

        @Test
        @DisplayName("닉네임이 10자를 초과하면 예외가 발생한다")
        fun `닉네임 검증 - 길이 초과`() {
            val longNickname = "가".repeat(Member.NICKNAME_MAX_LENGTH + 1)
            val member = reconstitutedEmailMember()

            val exception = assertThrows<MemberException> {
                member.setupProfile("testuser1", longNickname)
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_TOO_LONG)
        }

        @Test
        @DisplayName("닉네임이 정확히 10자일 때는 통과한다")
        fun `닉네임 검증 - 길이 경계값`() {
            val exactNickname = "가".repeat(Member.NICKNAME_MAX_LENGTH)
            val member = reconstitutedEmailMember()

            member.setupProfile("testuser1", exactNickname)

            assertThat(member.nickname!!.length).isEqualTo(Member.NICKNAME_MAX_LENGTH)
        }

        @Test
        @DisplayName("닉네임에 특수문자가 포함되면 예외가 발생한다")
        fun `닉네임 검증 - 특수문자 포함`() {
            val member = reconstitutedEmailMember()

            val exception = assertThrows<MemberException> {
                member.setupProfile("testuser1", "닉네임@특수")
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT)
        }

        @Test
        @DisplayName("한글, 영문, 숫자, 공백으로 구성된 닉네임은 통과한다")
        fun `닉네임 검증 - 정상 케이스`() {
            val member = reconstitutedEmailMember()

            member.setupProfile("testuser1", "테스트 User1")

            assertThat(member.nickname).isEqualTo("테스트 User1")
        }
    }

    @Nested
    @DisplayName("updateProfile 메서드")
    inner class UpdateProfile {

        @Test
        @DisplayName("닉네임을 수정할 수 있다")
        fun `프로필 수정 - 닉네임만`() {
            val member = reconstitutedEmailMember()

            member.updateProfile(newNickname = "새닉네임", newProfileImage = null)

            assertThat(member.nickname).isEqualTo("새닉네임")
        }

        @Test
        @DisplayName("프로필 이미지를 수정할 수 있다")
        fun `프로필 수정 - 이미지만`() {
            val member = reconstitutedEmailMember()

            member.updateProfile(newNickname = null, newProfileImage = "https://new-image.com/img.jpg")

            assertThat(member.profileImage).isEqualTo("https://new-image.com/img.jpg")
        }

        @Test
        @DisplayName("수정시 updatedAt이 갱신된다")
        fun `프로필 수정 - 시간 갱신`() {
            val member = pastEmailMember()
            val before = LocalDateTime.now()

            member.updateProfile(newNickname = "새닉네임", newProfileImage = null)

            assertThat(member.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(member.createdAt).isEqualTo(PAST)
        }

        @Test
        @DisplayName("수정할 닉네임이 10자를 초과하면 예외가 발생한다")
        fun `프로필 수정 - 닉네임 길이 초과`() {
            val member = reconstitutedEmailMember()
            val longNickname = "가".repeat(Member.NICKNAME_MAX_LENGTH + 1)

            val exception = assertThrows<MemberException> {
                member.updateProfile(newNickname = longNickname, newProfileImage = null)
            }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_TOO_LONG)
        }
    }

    @Nested
    @DisplayName("changePassword 메서드")
    inner class ChangePassword {

        @Test
        @DisplayName("비밀번호를 변경할 수 있다")
        fun `비밀번호 변경 - 정상 케이스`() {
            val member = reconstitutedEmailMember()

            member.changePassword("newEncodedPassword")

            assertThat(member.password).isEqualTo("newEncodedPassword")
        }

        @Test
        @DisplayName("비밀번호 변경시 updatedAt이 갱신된다")
        fun `비밀번호 변경 - 시간 갱신`() {
            val member = pastEmailMember()
            val before = LocalDateTime.now()

            member.changePassword("newEncodedPassword")

            assertThat(member.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(member.createdAt).isEqualTo(PAST)
        }
    }

    @Nested
    @DisplayName("assignRole 메서드")
    inner class AssignRole {

        @Test
        @DisplayName("역할을 부여할 수 있다")
        fun `역할 부여 - 정상 케이스`() {
            val member = reconstitutedEmailMember()

            member.assignRole(1L)

            assertThat(member.roleId).isEqualTo(1L)
        }

        @Test
        @DisplayName("역할 부여시 updatedAt이 갱신된다")
        fun `역할 부여 - 시간 갱신`() {
            val member = pastEmailMember()
            val before = LocalDateTime.now()

            member.assignRole(1L)

            assertThat(member.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(member.createdAt).isEqualTo(PAST)
        }
    }

    @Nested
    @DisplayName("verifyEmail 메서드")
    inner class VerifyEmail {

        @Test
        @DisplayName("이메일을 인증할 수 있다")
        fun `이메일 인증 - 정상 케이스`() {
            val member = reconstitutedEmailMember()
            assertThat(member.emailVerified).isFalse()

            member.verifyEmail()

            assertThat(member.emailVerified).isTrue()
        }

        @Test
        @DisplayName("이메일 인증시 updatedAt이 갱신된다")
        fun `이메일 인증 - 시간 갱신`() {
            val member = pastEmailMember()
            val before = LocalDateTime.now()

            member.verifyEmail()

            assertThat(member.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(member.createdAt).isEqualTo(PAST)
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 Member를 복원한다")
        fun `복원 - 정상 케이스`() {
            val now = LocalDateTime.now()
            val member = Member.reconstitute(
                id = 1L,
                memberId = "testuser1",
                nickname = "테스트닉네임",
                roleId = 1L,
                profileImage = "https://example.com/img.jpg",
                provider = SocialProvider.EMAIL,
                socialId = null,
                email = "test@example.com",
                password = "encodedPassword",
                emailVerified = true,
                createdAt = now,
                updatedAt = now
            )

            assertThat(member.id.value).isEqualTo(1L)
            assertThat(member.memberId).isEqualTo("testuser1")
            assertThat(member.roleId).isEqualTo(1L)
            assertThat(member.emailVerified).isTrue()
        }
    }

    private fun reconstitutedEmailMember(): Member {
        return Member.reconstitute(
            id = 1L,
            memberId = "testuser1",
            nickname = "테스트닉네임",
            roleId = null,
            profileImage = "",
            provider = SocialProvider.EMAIL,
            socialId = null,
            email = "test@example.com",
            password = "encodedPassword",
            emailVerified = false,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )
    }

    private fun createMemberWith(memberId: String?, nickname: String?): Member {
        return Member.reconstitute(
            id = 1L,
            memberId = memberId,
            nickname = nickname,
            roleId = null,
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "google-12345",
            email = "test@example.com",
            password = null,
            emailVerified = true,
            createdAt = LocalDateTime.now(),
            updatedAt = LocalDateTime.now()
        )
    }

    /** reconstitutedEmailMember와 같은 상태이고 createdAt·updatedAt만 과거 고정값이다. */
    private fun pastEmailMember(): Member = Member.reconstitute(
        id = 1L,
        memberId = "testuser1",
        nickname = "테스트닉네임",
        roleId = null,
        profileImage = "",
        provider = SocialProvider.EMAIL,
        socialId = null,
        email = "test@example.com",
        password = "encodedPassword",
        emailVerified = false,
        createdAt = PAST,
        updatedAt = PAST
    )

    /** createSocialMember와 같은 상태이고 createdAt·updatedAt만 과거 고정값이다. */
    private fun pastSocialMember(): Member = Member.reconstitute(
        id = 0L,
        memberId = null,
        nickname = null,
        roleId = null,
        profileImage = "https://example.com/profile.jpg",
        provider = SocialProvider.GOOGLE,
        socialId = "google-12345",
        email = "social@example.com",
        password = null,
        emailVerified = true,
        createdAt = PAST,
        updatedAt = PAST
    )

    private companion object {
        val PAST: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
    }

    private fun createSocialMember(): Member {
        return Member.createSocialMember(
            profileImage = "https://example.com/profile.jpg",
            provider = SocialProvider.GOOGLE,
            socialId = "google-12345",
            email = "social@example.com"
        )
    }
}
