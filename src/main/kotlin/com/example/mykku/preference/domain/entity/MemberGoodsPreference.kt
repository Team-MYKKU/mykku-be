package com.example.mykku.preference.domain.entity

import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.PreferenceId

class MemberGoodsPreference private constructor(
    val id: PreferenceId,
    val memberId: Long,
    val goodsType: GoodsType
) {
    companion object {
        fun create(
            memberId: Long,
            goodsType: GoodsType
        ): MemberGoodsPreference {
            return MemberGoodsPreference(
                id = PreferenceId(0),
                memberId = memberId,
                goodsType = goodsType
            )
        }

        fun reconstitute(
            id: PreferenceId,
            memberId: Long,
            goodsType: GoodsType
        ): MemberGoodsPreference {
            return MemberGoodsPreference(
                id = id,
                memberId = memberId,
                goodsType = goodsType
            )
        }
    }
}
