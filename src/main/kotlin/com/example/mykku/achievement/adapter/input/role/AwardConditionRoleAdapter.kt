package com.example.mykku.achievement.adapter.input.role

import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.role.application.port.output.AwardConditionRolePort
import org.springframework.stereotype.Component

@Component
class AwardConditionRoleAdapter : AwardConditionRolePort {

    override fun isAwardConditionKey(roleName: String): Boolean =
        TitleThreshold.entries.any { it.roleName == roleName }
}
