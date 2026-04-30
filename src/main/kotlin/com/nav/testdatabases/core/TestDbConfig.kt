package com.nav.testdatabases.core

class TestDbConfig {
  var testUser: DbUser = DbUser("pgtestuser", "pgtestpass", "NOSUPERUSER NOCREATEDB NOCREATEROLE")
  var adminUser: DbUser = DbUser("postgres", "postgres", null)
  var migrationUser: DbUser =
      DbUser("pgmigrateuser", "pgmigrateuser", "NOSUPERUSER NOCREATEDB NOCREATEROLE")
  var testUserOwnsTestDb: Boolean = true
  var dbHostname: String = "localhost"

  // used when establishing the root connection to the db. the jdbc driver for postgres requires a
  // db to connect to
  var systemDatabaseName: String = "postgres"

  // number of characters to use to identify the template db from the hash. The total length of a db
  // name in postgres is
  // 63 characters, so this should be small
  @JvmField var hashLength: Int = 10

  data class DbUser(val username: String, val password: String, val roles: String?)
}
