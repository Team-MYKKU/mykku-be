package com.example.mykku.member.application.usecase

import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.member.application.dto.MemberProfileResult
import com.example.mykku.member.application.dto.UpdateProfileCommand
import com.example.mykku.member.application.port.input.UpdateMemberProfileUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.application.port.output.ProfileImageObservationPort
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.exception.MemberException
import com.example.mykku.role.application.usecase.RepresentativeRoleReader
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class UpdateMemberProfileUseCaseImpl(
    private val memberRepository: MemberRepository,
    private val representativeRoleReader: RepresentativeRoleReader,
    private val imageUploadService: ImageUploadService,
    private val imageCleanupPort: ImageCleanupPort,
    private val profileImageObservation: ProfileImageObservationPort
) : UpdateMemberProfileUseCase {

    override fun updateProfile(member: Member, command: UpdateProfileCommand): MemberProfileResult {
        validateNicknameNotDuplicated(member, command.nickname)

        val previousProfileImage = member.profileImage
        val newProfileImage = resolveProfileImageUrl(command)
        val savedMember = memberRepository.saveOnLatest(member) { it.updateProfile(command.nickname, newProfileImage) }
        newProfileImage?.let { profileImageObservation.profileImageSaved(member.id.value, previousProfileImage, it) }

        return MemberProfileResult.from(savedMember, representativeRoleReader.read(savedMember.roleId))
    }

    private fun validateNicknameNotDuplicated(member: Member, newNickname: String?) {
        if (newNickname == null || newNickname == latestNicknameOf(member)) return
        if (memberRepository.existsByNickname(newNickname)) {
            throw MemberException.nicknameAlreadyExists()
        }
    }

    private fun latestNicknameOf(member: Member): String? = memberRepository.findById(member.id)?.nickname

    private fun resolveProfileImageUrl(command: UpdateProfileCommand): String? {
        val file = command.profileImageFile?.takeIf { !it.isEmpty } ?: return command.profileImage
        return imageUploadService.uploadImage(file, PROFILE_IMAGE_PATH_PREFIX).url
            .also { imageCleanupPort.deleteOnRollback(listOf(it)) }
    }

    companion object {
        private const val PROFILE_IMAGE_PATH_PREFIX = "profile-images"
    }
}
