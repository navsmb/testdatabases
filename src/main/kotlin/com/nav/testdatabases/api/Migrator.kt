package com.nav.testdatabases.api

import javax.sql.DataSource

interface Migrator {
  fun migrate(dataSource: DataSource)

  fun hash(): String
}
