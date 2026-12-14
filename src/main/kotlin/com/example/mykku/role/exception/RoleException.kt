package com.example.mykku.role.exception

import com.example.mykku.common.exception.BaseDomainException

class RoleException(
    errorCode: RoleErrorCode,
    additionalMessage: String? = null,
    cause: Throwable? = null
) : BaseDomainException(errorCode, additionalMessage, cause) {

    companion object {
        fun roleNotFound(): RoleException = RoleException(RoleErrorCode.ROLE_NOT_FOUND)
        fun roleInUse(): RoleException = RoleException(RoleErrorCode.ROLE_IN_USE)

        fun roleNameIsAwardConditionKey(): RoleException =
            RoleException(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY)

        fun memberRoleNotFound(): RoleException = RoleException(RoleErrorCode.MEMBER_ROLE_NOT_FOUND)
        fun memberRoleUnauthorized(): RoleException = RoleException(RoleErrorCode.MEMBER_ROLE_UNAUTHORIZED)
    }
}
