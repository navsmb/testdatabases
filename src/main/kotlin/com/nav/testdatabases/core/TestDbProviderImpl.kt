package com.nav.testdatabases.core

import com.nav.testdatabases.api.*
import jakarta.inject.Inject
import java.sql.Connection
import java.sql.ResultSet
import java.sql.SQLException
import java.util.*
import javax.sql.DataSource
import kotlin.random.Random
import org.checkerframework.checker.tainting.qual.Untainted
import org.postgresql.util.PSQLException

class TestDbProviderImpl
@Inject
constructor(private val dataSourceFactory: DataSourceFactory, private val migrator: Migrator) :
    TestDbProvider {
  override fun createTestDb(config: TestDbConfig): DbInstance {
    val adminUser: DataSource =
        dataSourceFactory.get(config.adminUser, config.dbHostname, config.systemDatabaseName)
    try {
      adminUser.connection.use { adminConn ->

        // Create the users that will migrate the db and be used for tests
        ensureUserExists(adminConn, config.migrationUser)
        ensureUserExists(adminConn, config.testUser)

        // determine the template name and ensure it exists
        val templateName = getTemplateName(config.hashLength)
        ensureTemplateDbExists(adminConn, config.migrationUser, templateName, config.dbHostname)

        // create the test db
        val testDbOwner: DbUser =
            if (config.testUserOwnsTestDb) config.testUser else config.migrationUser
        val testDbName = createTestDbInstance(adminConn, testDbOwner.username, templateName)

        // provide the datasource for tests
        return DbInstance(
            config,
            dataSourceFactory.get(testDbOwner, config.dbHostname, testDbName),
            testDbName,
        )
      }
    } catch (e: SQLException) {
      throw RuntimeException(e)
    }
  }

  override fun dropTestDBInstance(instance: DbInstance) {
    val adminUser: DataSource =
        dataSourceFactory.get(
            instance.config.adminUser,
            instance.config.dbHostname,
            instance.config.systemDatabaseName,
        )
    try {
      adminUser.connection.use { conn ->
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
    withAdvisoryLock(
        adminConn,
        TEST_DB_USER_ADVISORY_LOCK_ID,
        SQLRunnable {
          val roleExists: Boolean
          val query = "SELECT EXISTS (SELECT from pg_catalog.pg_roles WHERE rolname = ?)"
          adminConn.prepareStatement(query).use { ps ->
            ps.setString(1, user.username)
            ps.execute()
            val rs: ResultSet = ps.resultSet
            if (!rs.next()) {
              throw RuntimeException("no result from existence check")
            }
            roleExists = rs.getBoolean(1)
            if (rs.next()) {
              throw RuntimeException("should be exactly one result")
            }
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
                return@SQLRunnable
              }
              throw RuntimeException(e)
            }
            adminConn.createStatement().use { stmt ->
              stmt.execute(
                  "ALTER ROLE \"${user.username}\" WITH LOGIN PASSWORD '${user.password}' ${user.roles}"
              )
            }
          }
        },
    )
  }

  /**
   * Hashes the migrations to determine the template db name
   *
   * @return the database name for the template
   */
  private fun getTemplateName(hashLength: Int): String {
    val hash = migrator.hash()
    return String.format("testdb_template_%s", hash.substring(0, hashLength))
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
      dbHostname: String,
  ) {
    try {
      withAdvisoryLock(
          adminConn,
          TEMPLATE_DB_ADVISORY_LOCK_ID,
      ) {
        val templateExists: Boolean
        var query =
            "SELECT EXISTS (SELECT FROM pg_database WHERE datname = ? AND datistemplate = true)"
        adminConn.prepareStatement(query).use { ps ->
          ps.setString(1, databaseName)
          ps.execute()
          val rs: ResultSet = ps.resultSet
          if (!rs.next()) {
            throw RuntimeException("no result from existence check")
          }
          templateExists = rs.getBoolean(1)
          if (rs.next()) {
            throw RuntimeException("should be exactly one result")
          }
        }
        if (!templateExists) {
          adminConn.createStatement().use { stmt ->
            stmt.execute(String.format("DROP DATABASE IF EXISTS \"%s\"", databaseName))
          }
          adminConn.createStatement().use { stmt ->
            stmt.execute("CREATE DATABASE \"${databaseName}\" OWNER \"${user.username}\"")
          }
          val migrationDataSource: DataSource =
              dataSourceFactory.get(user, dbHostname, databaseName)

          migrator.migrate(migrationDataSource)
          query = "UPDATE pg_database SET datistemplate = true WHERE datname = ?"
          adminConn.prepareStatement(query).use { ps ->
            ps.setString(1, databaseName)
            ps.executeUpdate()
          }
        }
      }
    } catch (e: SQLException) {
      throw e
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

  fun interface SQLRunnable {
    @Throws(SQLException::class) fun run()
  }

  @Throws(SQLException::class)
  private fun withAdvisoryLock(adminConn: Connection, lockId: Int, runnable: SQLRunnable) {
    try {
      adminConn.createStatement().use { stmt ->
        stmt.execute(String.format("SELECT pg_advisory_lock(%d)", lockId))
        runnable.run()
      }
    } finally {
      adminConn.createStatement().use { stmt ->
        stmt.execute(String.format("SELECT pg_advisory_unlock(%d)", lockId))
      }
    }
  }

  companion object {
    // advisory lock IDs are used to ensure no competition for some DB operations that only need to
    // run once across
    // multiple test processes, and could otherwise fail the db setup and therefore the test suites
    private const val TEMPLATE_DB_ADVISORY_LOCK_ID = 12345
    private const val TEST_DB_USER_ADVISORY_LOCK_ID = 54321

    // this sql state isn't encoded in any libraries, so we're putting it here
    private const val PSQL_DUPLICATE_OBJECT_SQL_STATE = "42710"
  }
}
