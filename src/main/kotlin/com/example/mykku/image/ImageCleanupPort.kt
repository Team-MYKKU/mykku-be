package com.example.mykku.image

interface ImageCleanupPort {
    fun deleteAfterCommit(urls: Collection<String>)

    fun deleteOnRollback(urls: Collection<String>)

    fun discard(urls: Collection<String>)
}
