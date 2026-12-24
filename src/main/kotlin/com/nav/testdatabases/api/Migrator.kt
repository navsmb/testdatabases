package com.nav.testdatabases.api

import javax.sql.DataSource

interface Migrator {
  /** Runs the migrations against [dataSource]. Called once per template database, not per test. */
  fun migrate(dataSource: DataSource)

  /**
   * Identifies the migration set. The provider migrates one template database per distinct hash and
   * clones every test database from it, so different migration sets must return different hashes
   * and editing a migration must change the hash — otherwise tests run against a stale template.
   */
  fun hash(): String
}
