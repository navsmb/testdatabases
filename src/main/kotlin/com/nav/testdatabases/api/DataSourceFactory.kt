package com.nav.testdatabases.api

import javax.sql.DataSource

interface DataSourceFactory {
  fun get(user: DbUser, host: String, port: Int, dbName: String): DataSource
}
