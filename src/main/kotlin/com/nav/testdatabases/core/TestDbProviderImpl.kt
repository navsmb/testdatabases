package com.nav.testdatabases.core

import com.nav.testdatabases.api.*
import jakarta.inject.Inject
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.util.*
import kotlin.random.Random
import org.checkerframework.checker.tainting.qual.Untainted
import org.postgresql.util.PSQLException

class TestDbProviderImpl
@Inject
constructor(private val dataSourceFactory: DataSourceFactory, private val migrator: Migrator) :
    TestDbProvider {
  override fun createTestDb(config: TestDbConfig): DbInstance {
    val adminDatasource =
        dataSourceFactory.get(
            config.adminUser,
            config.dbHost,
            config.dbPort,
            config.systemDatabaseName,
        )
    try {
      adminDatasource.connection.use { adminConn ->

        // Create the users that will migrate the db and be used for tests
        ensureUserExists(adminConn, config.migrationUser)
        ensureUserExists(adminConn, config.testUser)

        // determine the template name and ensure it exists
        val templateName = getTemplateName(config.hashLength)
        ensureTemplateDbExists(
            adminConn,
            config.migrationUser,
            templateName,
            config.dbHost,
            config.dbPort,
        )

        // create the test db
        val testDbName =
            createTestDbInstance(adminConn, config.migrationUser.username, templateName)

        // provide the datasource for tests
        val testDatasource =
            dataSourceFactory.get(config.testUser, config.dbHost, config.dbPort, testDbName)
        return DbInstance(config, testDatasource, testDbName)
      }
    } catch (e: SQLException) {
      throw RuntimeException(e)
    }
  }

  override fun dropTestDBInstance(instance: DbInstance) {
    val dbConfig = instance.config
    val adminDatasource =
        dataSourceFactory.get(
            dbConfig.adminUser,
            dbConfig.dbHost,
            dbConfig.dbPort,
            dbConfig.systemDatabaseName,
        )
    try {
      adminDatasource.connection.use { conn ->
        conn.createStatement().use { stmt ->
          stmt.execute("DROP DATABASE IF EXISTS \"${instance.dbName}\"")
        }
      }
    } catch (e: SQLException) {
      throw RuntimeException(e)
    }
  }

  /**
   * Checks if the test user has already been created and creates it if it doesn't.
   *
   * This doesn't update passwords or roles if the user already exists
   *
   * @param adminConn adminuser connection (for creating the user/role)
   * @param user username for the user that will own the template database
   * @throws SQLException if any query fails
   */
  @Throws(SQLException::class)
  private fun ensureUserExists(adminConn: Connection, user: DbUser) {
    withAdvisoryLock(adminConn, TEST_DB_USER_ADVISORY_LOCK_ID) {
      val roleExists: Boolean
      adminConn
          .prepareStatement("SELECT EXISTS (SELECT from pg_catalog.pg_roles WHERE rolname = ?)")
          .use { ps ->
            ps.setString(1, user.username)
            ps.execute()
            roleExists = booleanOrThrow(ps.resultSet)
          }
      if (!roleExists) { // role does not exist, create it
        try {
          adminConn.createStatement().use { stmt ->
            stmt.execute("CREATE ROLE \"${user.username}\"")
          }
        } catch (e: PSQLException) {
          if (
              PSQL_DUPLICATE_OBJECT_SQL_STATE == e.sqlState &&
                  null != e.serverErrorMessage &&
                  "CreateRole" == e.serverErrorMessage!!.routine
          ) {
            // role was created by another concurrent run of TestDBProvider,
            // we can assume that one is good and use it.
            return@withAdvisoryLock
          }
          throw RuntimeException(e)
        }
        adminConn.createStatement().use { stmt ->
          stmt.execute(
              "ALTER ROLE \"${user.username}\" WITH LOGIN PASSWORD '${user.password}' ${user.roles}"
          )
        }
      }
    }
  }

  private fun booleanOrThrow(resultSet: ResultSet): Boolean {
    if (!resultSet.next()) {
      throw RuntimeException("no result from existence check")
    }
    val booleanResult = resultSet.getBoolean(1)
    if (resultSet.next()) {
      throw RuntimeException("should be exactly one result")
    }
    return booleanResult
  }

  /**
   * Hashes the migrations to determine the template db name
   *
   * @return the database name for the template
   */
  private fun getTemplateName(hashLength: Int): String {
    val hash = migrator.hash()
    return "testdb_template_${hash.substring(0, hashLength)}"
  }

  /**
   * Checks for the existence of the template db named in DB config, and creates it if it doesn't
   * exist. This runs the migrations and won't consider the database as existing if it's not fully
   * migrated.
   *
   * @param adminConn adminuser database connection
   * @param user template database config with user able to run the migrations
   * @throws SQLException if any query fails
   */
  @Throws(SQLException::class)
  private fun ensureTemplateDbExists(
      adminConn: Connection,
      user: DbUser,
      databaseName: String,
      dbHost: String,
      dbPort: Int,
  ) {
    withAdvisoryLock(
        adminConn,
        TEMPLATE_DB_ADVISORY_LOCK_ID,
    ) {
      val templateExists: Boolean
      adminConn
          .prepareStatement(
              "SELECT EXISTS (SELECT FROM pg_database WHERE datname = ? AND datistemplate = true)"
          )
          .use { ps ->
            ps.setString(1, databaseName)
            ps.execute()
            templateExists = booleanOrThrow(ps.resultSet)
          }
      if (!templateExists) {
        adminConn.createStatement().use { stmt ->
          stmt.execute("DROP DATABASE IF EXISTS \"$databaseName\"")
        }
        adminConn.createStatement().use { stmt ->
          stmt.execute("CREATE DATABASE \"${databaseName}\" OWNER \"${user.username}\"")
        }
        val migrationDataSource = dataSourceFactory.get(user, dbHost, dbPort, databaseName)

        migrator.migrate(migrationDataSource)
        adminConn
            .prepareStatement("UPDATE pg_database SET datistemplate = true WHERE datname = ?")
            .use { ps ->
              ps.setString(1, databaseName)
              ps.executeUpdate()
            }
      }
    }
  }

  /**
   * Creates the database to be passed to the test
   *
   * @param adminConn adminuser db connection to create the database
   * @return A modified db config with the db instance name
   * @throws SQLException if any query fails
   */
  @Throws(SQLException::class)
  private fun createTestDbInstance(
      adminConn: Connection,
      dbOwner: String,
      templateName: String,
  ): String {
    // max length of a db name is 63 chars
    val instanceId = HexFormat.of().formatHex(@Untainted Random.nextBytes(5))
    val instanceName = "${templateName}_${instanceId}"

    adminConn.createStatement().use { stmt ->
      stmt.execute(
          "CREATE DATABASE \"${instanceName}\" WITH TEMPLATE \"${templateName}\" OWNER \"${dbOwner}\""
      )
    }
    return instanceName
  }

  @Throws(SQLException::class)
  private fun withAdvisoryLock(adminConn: Connection, lockId: Int, runnable: () -> Unit) {
    try {
      adminConn.createStatement().use { stmt -> stmt.execute("SELECT pg_advisory_lock(${lockId})") }
      runnable()
    } finally {
      adminConn.createStatement().use { stmt ->
        stmt.execute("SELECT pg_advisory_unlock(${lockId})")
      }
    }
  }

  companion object {
    // advisory lock IDs are used to ensure no competition for some DB operations that only need to
    // run once across multiple test processes, and could otherwise fail the db setup and therefore
    // the test suites
    private const val TEMPLATE_DB_ADVISORY_LOCK_ID = 12345
    private const val TEST_DB_USER_ADVISORY_LOCK_ID = 54321

    // this sql state isn't encoded in any libraries, so we're putting it here
    private const val PSQL_DUPLICATE_OBJECT_SQL_STATE = "42710"
  }
}
