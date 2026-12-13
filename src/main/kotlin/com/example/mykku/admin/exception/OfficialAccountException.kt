package com.example.mykku.admin.exception

import com.example.mykku.common.exception.BaseDomainException

class OfficialAccountException(
    val problem: OfficialAccountProblem
) : BaseDomainException(AdminErrorCode.INVALID_REQUEST, problem.message)
