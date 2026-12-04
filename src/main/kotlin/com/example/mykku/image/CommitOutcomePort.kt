package com.example.mykku.image

fun interface CommitOutcomePort {
    fun watchCurrentTransaction(): CommitOutcome
}

fun interface CommitOutcome {
    fun commitCallFailed(): Boolean

    companion object {
        val UNOBSERVED = CommitOutcome { false }
    }
}
