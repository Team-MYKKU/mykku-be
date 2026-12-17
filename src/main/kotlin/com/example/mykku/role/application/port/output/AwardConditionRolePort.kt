package com.example.mykku.role.application.port.output

interface AwardConditionRolePort {
    fun isAwardConditionKey(roleName: String): Boolean
}
