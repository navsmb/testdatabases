package com.nav.testdatabases.api

/**
 * Server and credentials for test databases.
 *
 * [testUser] is created on the server and owns and connects to the test database. [migrationUser]
 * runs the migrations and defaults to the test user; when set to a distinct user it owns everything
 * the migrations create, and the migrations are then responsible for granting the test user access.
 */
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
