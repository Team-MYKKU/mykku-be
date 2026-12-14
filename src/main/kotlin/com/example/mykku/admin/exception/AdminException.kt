package com.example.mykku.admin.exception

import com.example.mykku.common.exception.BaseDomainException

class AdminException(
    errorCode: AdminErrorCode
) : BaseDomainException(errorCode) {

    companion object {
        fun unauthorized() = AdminException(AdminErrorCode.UNAUTHORIZED)
    }
}
