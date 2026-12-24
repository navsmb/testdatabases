package com.nav.testdatabases.api

interface TestDbProvider {
  /**
   * Creates a database for a single test. Connects as the admin user, creates the migration and
   * test roles, migrates one template database per distinct [Migrator] hash (guarded by advisory
   * locks), and clones the test database from that template. The returned datasource connects as
   * the test user.
   */
  fun createTestDb(config: TestDbConfig): DbInstance

  /** Drops the test database. Roles created by [createTestDb] are left in place for reuse. */
  fun dropTestDBInstance(instance: DbInstance)
}
