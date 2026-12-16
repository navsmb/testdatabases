package com.nav.testdatabases.api

/** [roles] is a PostgreSQL role-attribute string, e.g. `NOSUPERUSER NOCREATEDB NOCREATEROLE`. */
data class DbUser(
    val username: String,
    val password: String,
    val roles: String?,
)
