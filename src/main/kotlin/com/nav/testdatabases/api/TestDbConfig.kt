package com.nav.testdatabases.api

data class TestDbConfig
@JvmOverloads
constructor(
    val testUser: DbUser =
        DbUser("pgtestuser", "pgtestpass", "NOSUPERUSER NOCREATEDB NOCREATEROLE"),
    val adminUser: DbUser = DbUser("postgres", "postgres", null),
    val migrationUser: DbUser = testUser,
    val dbHost: String = "localhost",
    val dbPort: Int = 5432,

    // used when establishing the root connection to the db. the jdbc driver for postgres requires a
    // db to connect to
    val systemDatabaseName: String = "postgres",

    // number of characters to use to identify the template db from the hash. The total length of a
    // db name in postgres is 63 characters, so this should be small
    val hashLength: Int = 10,
)
