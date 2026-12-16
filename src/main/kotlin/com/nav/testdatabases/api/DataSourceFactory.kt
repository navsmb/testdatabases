package com.nav.testdatabases.api

import javax.sql.DataSource
import org.postgresql.ds.PGSimpleDataSource

class DataSourceFactory {
  fun get(user: DbUser, hostname: String, dbName: String): DataSource {
    val dataSource = PGSimpleDataSource()
    dataSource.setServerNames(arrayOf(hostname))
    dataSource.databaseName = dbName
    dataSource.user = user.username
    dataSource.password = user.password
    return dataSource
  }
}
