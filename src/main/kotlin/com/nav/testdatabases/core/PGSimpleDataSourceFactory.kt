package com.nav.testdatabases.core

import com.nav.testdatabases.api.DataSourceFactory
import com.nav.testdatabases.api.DbUser
import javax.sql.DataSource
import org.postgresql.ds.PGSimpleDataSource

class PGSimpleDataSourceFactory : DataSourceFactory {
  override fun get(user: DbUser, host: String, port: Int, dbName: String): DataSource {
    val dataSource = PGSimpleDataSource()
    dataSource.setServerNames(arrayOf(host))
    dataSource.setPortNumbers(intArrayOf(port))
    dataSource.databaseName = dbName
    dataSource.user = user.username
    dataSource.password = user.password
    return dataSource
  }
}
