# testdatabases

[![CI](https://github.com/navsmb/testdatabases/actions/workflows/test.yml/badge.svg)](https://github.com/navsmb/testdatabases/actions/workflows/test.yml)

Kotlin library that provisions throwaway PostgreSQL test databases from a
migrated template. It is a port of
[pgtestdb](https://github.com/peterldowns/pgtestdb) for the JVM.

Migrating a fresh database per test is slow. This library migrates a single
template database per migration set (keyed by a hash of the migrations,
guarded by advisory locks) and gives each test its own database cloned from
that template with `CREATE DATABASE ... TEMPLATE`, so tests get isolated,
fully-migrated databases without paying the migration cost every time.

Migration is pluggable: `TestDbProviderImpl` takes any `Migrator` from the api
package. Flyway is not a requirement — `FlywayMigrator` in
`testdatabases-flyway` is just the implementation this repo ships.

## Artifacts

| Coordinate | Contents |
| --- | --- |
| `com.nav.testdatabases:testdatabases-api` | `TestDbProvider`, `TestDbConfig`, `DataSourceFactory`, `Migrator`, `DbUser`, `DbInstance` |
| `com.nav.testdatabases:testdatabases-core` | `TestDbProviderImpl`, `PGSimpleDataSourceFactory` |
| `com.nav.testdatabases:testdatabases-flyway` | `FlywayMigrator` |
| `com.nav.testdatabases:testdatabases-bom` | Version management for the above |

Releases are on Maven Central; snapshots are published to the [Central Portal
snapshot repository](https://central.sonatype.org/publish/publish-portal-snapshots/)
on every merge to main.

## Usage

The library needs a PostgreSQL server it can reach (anything recent;
`docker compose up postgres` or
[testcontainers](https://java.testcontainers.org/modules/postgresql/) both
work). It connects as `adminUser`, creates the `testUser` role, and hands you
datasources — no other setup on the server.

```kotlin
val flyway =
    Flyway.configure()
        .locations("classpath:db/migrations")
        .validateMigrationNaming(true)
        .load()
val provider = TestDbProviderImpl(PGSimpleDataSourceFactory(), FlywayMigrator(flyway))

val config = TestDbConfig(dbHost = dbHost, dbPort = dbPort)
val instance = provider.createTestDb(config)
// instance.dataSource connects as the test user to the fresh database
...
provider.dropTestDBInstance(instance)
```

`TestDbConfig` (all fields optional):

- `testUser` — a `DbUser(username, password, roles)`; the provider creates this
  role on the server and it owns and connects to the test database. `roles` is
  a PostgreSQL role-attribute string, default
  `pgtestuser` / `pgtestpass` / `NOSUPERUSER NOCREATEDB NOCREATEROLE`
- `adminUser` — a `DbUser` that connects to the server to create databases
  and roles (default `postgres` / `postgres`)
- `migrationUser` — a `DbUser`; runs the migrations, defaults to the test
  user. When set to a distinct user, it owns everything the migrations
  create, and the migrations are responsible for granting the test user
  access
- `dbHost`, `dbPort` — server to connect to (default `localhost:5432`)
- `systemDatabaseName` — database used for the initial admin connection
  (default `postgres`)
- `hashLength` — template name length derived from the migration hash
  (default 10; PostgreSQL names cap at 63 characters)

All implementation constructors are annotated `jakarta.inject.Inject` for
wiring in a DI container.

### Writing a custom migrator

`Migrator` has two methods, and the second one has teeth:

- `migrate(dataSource)` — run the migrations against the template database
  through the given datasource
- `hash()` — a string identifying the migration set. This is the template
  cache key: the provider migrates one template per distinct hash and clones
  every test database from it. Different migration sets must return different
  hashes, and editing a migration must change the hash — otherwise tests
  silently run against a stale template. `FlywayMigrator` hashes the
  migration resources' contents.

## Consuming from Bazel

```python
maven.install(
    artifacts = [
        "com.nav.testdatabases:testdatabases-core",
        "com.nav.testdatabases:testdatabases-flyway",  # only if using FlywayMigrator
    ],
    boms = ["com.nav.testdatabases:testdatabases-bom:0.1.0"],
    repositories = [
        "https://repo.maven.apache.org/maven2/",
        "https://central.sonatype.com/repository/maven-snapshots/",  # snapshots
    ],
)
```

## Releasing

Merges to main publish the current `-SNAPSHOT` version automatically. To cut a
release, run the `release` workflow from the Actions tab with the target
version; it publishes the signed bundle to Maven Central, then tags the release
and moves main to the next `-SNAPSHOT` version. The version lives in
`tools/versions.bzl`.

See [README.bazel.md](README.bazel.md) for developer tooling.
