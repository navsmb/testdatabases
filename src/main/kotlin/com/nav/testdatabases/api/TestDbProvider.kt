package com.nav.testdatabases.api

interface TestDbProvider {
  fun createTestDb(config: TestDbConfig): DbInstance

  fun dropTestDBInstance(instance: DbInstance)
}
