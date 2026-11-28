package com.example.mykku.util.dbclean

class CleanupRecord(val tables: SchemaTables, val truncated: List<String>, val writes: Map<String, Long>)
