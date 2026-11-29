package com.example.mykku.auth.adapter.output.oauth.audience

class AudienceRule private constructor(
    val allowed: Set<String>,
    private val enforceRequested: Boolean
) {
    val active: Boolean
        get() = allowed.isNotEmpty()

    val enforcing: Boolean
        get() = active && enforceRequested

    val enforceIgnored: Boolean
        get() = !active && enforceRequested

    val mode: String
        get() = if (enforcing) ENFORCE else OBSERVE

    fun allows(values: Collection<String?>): Boolean = values.filterNotNull().any { it in allowed }

    companion object {
        const val ENFORCE = "ENFORCE"
        const val OBSERVE = "OBSERVE"

        fun of(values: List<String>, enforce: Boolean): AudienceRule =
            AudienceRule(values.map { it.trim() }.filter { it.isNotEmpty() }.toSet(), enforce)
    }
}
