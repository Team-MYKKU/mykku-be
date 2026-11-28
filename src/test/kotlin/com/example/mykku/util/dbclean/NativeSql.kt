package com.example.mykku.util.dbclean

import jakarta.persistence.EntityManager

class NativeSql(private val entityManager: EntityManager) {

    fun update(statement: String) {
        entityManager.createNativeQuery(statement).executeUpdate()
    }

    fun text(query: String): String = entityManager.createNativeQuery(query).singleResult.toString()

    fun texts(query: String): List<String> = entityManager.createNativeQuery(query).resultList.map { it.toString() }

    fun row(query: String): List<String> =
        (entityManager.createNativeQuery(query).singleResult as Array<*>).map { it.toString() }

    fun pairs(query: String): Map<String, String> =
        rows(query).associate { it[0].toString() to it[1].toString() }

    fun counts(query: String): Map<String, Long> =
        rows(query).associate { it[0].toString() to (it[1] as Number).toLong() }

    private fun rows(query: String): List<Array<*>> =
        entityManager.createNativeQuery(query).resultList.map { it as Array<*> }
}
