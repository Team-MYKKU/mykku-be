package com.example.mykku.common.adapter.persistence

import org.hibernate.StaleObjectStateException
import org.springframework.orm.ObjectOptimisticLockingFailureException

object ChunkedIds {

    const val CHUNK_SIZE = 1000

    fun <T> select(keys: Collection<Long>, query: (List<Long>) -> List<T>): List<T> =
        keys.distinct().chunked(CHUNK_SIZE).flatMap(query)

    fun deleteExactly(entity: Class<*>, ids: Collection<Long>, delete: (List<Long>) -> Int) {
        ids.distinct().chunked(CHUNK_SIZE).forEach { chunk ->
            if (delete(chunk) < chunk.size) throw staleRows(entity, chunk)
        }
    }

    private fun staleRows(entity: Class<*>, ids: List<Long>): ObjectOptimisticLockingFailureException {
        val cause = StaleObjectStateException(entity.name, ids)
        return ObjectOptimisticLockingFailureException(entity, ids, cause.message.orEmpty(), cause)
    }
}
