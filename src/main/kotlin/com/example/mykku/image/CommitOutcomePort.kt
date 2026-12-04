package com.example.mykku.image

fun interface CommitOutcomePort {
    fun watchCurrentTransaction(): CommitOutcome
}

fun interface CommitOutcome {
    fun mayHaveCommitted(): Boolean

    companion object {
        val UNKNOWN = CommitOutcome { true }
    }
}
