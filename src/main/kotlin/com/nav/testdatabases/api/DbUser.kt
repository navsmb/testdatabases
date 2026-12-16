package com.nav.testdatabases.api

data class DbUser(
    val username: String,
    val password: String,
    val roles: String?,
)
