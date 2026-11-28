package com.example.mykku.util.dbclean

import jakarta.persistence.EntityManager

class NativeSql(private val entityManager: EntityManager) {

    fun update(statement: String) {
        entityManager.createNativeQuery(statement).executeUpdate()
    }

    fun text(query: String): String = entityManager.createNativeQuery(query).singleResult.toString()

    fun texts(query: String): List<String> = entityManager.createNativeQuery(query).resultList.map { it.toString() }
}
