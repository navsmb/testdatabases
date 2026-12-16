package com.nav.testdatabases.api

import javax.sql.DataSource

data class DbInstance(
    val config: TestDbConfig,
    val dataSource: DataSource,
    val dbName: String,
)
