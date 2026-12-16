package com.nav.testdatabases.core

import com.nav.testdatabases.api.DbUser
import com.nav.testdatabases.api.TestDbConfig
import com.nav.testdatabases.flyway.FlywayMigrator
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.testcontainers.postgresql.PostgreSQLContainer

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TestDbProviderImplTest {
  private val postgres =
      PostgreSQLContainer("postgres:18")
          .withDatabaseName("test")
          .withUsername("test")
          .withPassword("test")

  private lateinit var config: TestDbConfig

  @BeforeAll
  fun setUp() {
    postgres.start()
    config =
        TestDbConfig(
            adminUser = DbUser(postgres.username, postgres.password, ""),
            dbHost = postgres.host,
            dbPort = postgres.getMappedPort(5432),
        )
  }

  @AfterAll fun stopPostgres() = postgres.stop()

  @Test
  fun createdDbIsMigratedAndDropped() {
    val flyway =
        Flyway.configure().locations("classpath:db/migrations").validateMigrationNaming(true).load()

    val dataSourceFactory = PGSimpleDataSourceFactory()
    val provider = TestDbProviderImpl(dataSourceFactory, FlywayMigrator(flyway))
    val instance = provider.createTestDb(config)

    assertThat(instance.dbName).startsWith("testdb_template_")
    instance.dataSource.connection.use { conn ->
      conn.prepareStatement("SELECT name FROM test_table WHERE id = 1").use { ps ->
        ps.executeQuery().use { rs ->
          assertThat(rs.next()).isTrue()
          assertThat(rs.getString(1)).isEqualTo("from-migration")
        }
      }
    }

    provider.dropTestDBInstance(instance)

    val adminDataSource =
        dataSourceFactory.get(
            config.adminUser,
            config.dbHost,
            config.dbPort,
            config.systemDatabaseName,
        )
    adminDataSource.connection.use { conn ->
      conn.prepareStatement("SELECT EXISTS (SELECT FROM pg_database WHERE datname = ?)").use { ps ->
        ps.setString(1, instance.dbName)
        ps.executeQuery().use { rs ->
          assertThat(rs.next()).isTrue()
          assertThat(rs.getBoolean(1)).isFalse()
        }
      }
    }
  }

  @Test
  fun distinctMigrationUserSeparation() {
    // a distinct location set gives this scenario its own template db, one created by
    // the migration user rather than whichever test ran first
    val flyway =
        Flyway.configure()
            .locations("classpath:db/migrations-separation")
            .validateMigrationNaming(true)
            .load()
    val dataSourceFactory = PGSimpleDataSourceFactory()
    val provider = TestDbProviderImpl(dataSourceFactory, FlywayMigrator(flyway))
    val separationConfig =
        TestDbConfig(
            adminUser = DbUser(postgres.username, postgres.password, ""),
            migrationUser =
                DbUser("pgmigrateuser", "pgmigratepass", "NOSUPERUSER NOCREATEDB NOCREATEROLE"),
            dbHost = postgres.host,
            dbPort = postgres.getMappedPort(5432),
        )

    val instance = provider.createTestDb(separationConfig)

    // the datasource connects as the test user, so readable rows prove the migration's
    // grants carry the separation, not any ownership transfer
    instance.dataSource.connection.use { conn ->
      conn.prepareStatement("SELECT name FROM test_table WHERE id = 1").use { ps ->
        ps.executeQuery().use { rs ->
          assertThat(rs.next()).isTrue()
          assertThat(rs.getString(1)).isEqualTo("from-migration")
        }
      }
    }

    val adminDataSource =
        dataSourceFactory.get(
            separationConfig.adminUser,
            separationConfig.dbHost,
            separationConfig.dbPort,
            separationConfig.systemDatabaseName,
        )
    adminDataSource.connection.use { conn ->
      conn
          .prepareStatement("SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = ?")
          .use { ps ->
            ps.setString(1, instance.dbName)
            ps.executeQuery().use { rs ->
              assertThat(rs.next()).isTrue()
              assertThat(rs.getString(1)).isEqualTo("pgmigrateuser")
            }
          }
    }

    provider.dropTestDBInstance(instance)
  }
}
