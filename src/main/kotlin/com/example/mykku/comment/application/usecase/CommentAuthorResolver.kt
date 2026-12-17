package com.example.mykku.comment.application.usecase

import com.example.mykku.comment.application.dto.CommentAuthorResult
import com.example.mykku.member.application.usecase.MemberRoleReader
import org.springframework.stereotype.Component

@Component
class CommentAuthorResolver(
    private val memberRoleReader: MemberRoleReader
) {
    fun resolve(memberIds: List<Long>): Map<Long, CommentAuthorResult> {
        if (memberIds.isEmpty()) return emptyMap()
        val members = memberRoleReader.findMembers(memberIds)
        val rolesById = memberRoleReader.findRoles(members.values)
        return members.mapValues { (_, member) -> CommentAuthorResult.of(member, member.roleId?.let(rolesById::get)) }
    }
}
