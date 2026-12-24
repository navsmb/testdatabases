package com.nav.testdatabases.flyway

import com.nav.testdatabases.api.Migrator
import jakarta.inject.Inject
import javax.sql.DataSource
import okio.HashingSink
import okio.blackholeSink
import okio.buffer
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.configuration.ClassicConfiguration
import org.flywaydb.core.api.migration.JavaMigration
import org.flywaydb.core.internal.scanner.Scanner

/**
 * Migrates with the injected [Flyway] configuration; [hash] covers the SQL migration resources'
 * contents.
 */
class FlywayMigrator @Inject constructor(private val flyway: Flyway) : Migrator {
  override fun migrate(dataSource: DataSource) {
    // copy the injected configuration rather than mutate it; each migration targets a
    // different database cloned from the template
    val configuration = ClassicConfiguration(flyway.configuration)
    configuration.dataSource = dataSource
    Flyway(configuration).migrate()
  }

  override fun hash(): String {
    val configuration = flyway.configuration
    val scanner = Scanner(JavaMigration::class.java, configuration, configuration.locations)

    val resources =
        scanner.getResources(configuration.sqlMigrationPrefix, *configuration.sqlMigrationSuffixes)
    val hashingSink = HashingSink.sha256(blackholeSink())
    hashingSink.buffer().use { sink ->
      resources.forEach { resource -> sink.writeUtf8(resource.read().readText()) }
    }
    return hashingSink.hash.hex()
  }
}
