package komikku.desktop.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File
import java.util.Properties

object DatabaseFactory {
    private val logger = KotlinLogging.logger {}

    fun create(file: File): Database {
        file.parentFile.mkdirs()
        val props =
            Properties().apply {
                put("foreign_keys", "true")
                put("journal_mode", "WAL")
                put("synchronous", "NORMAL")
            }
        val driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}", props)
        val currentVersion =
            driver
                .executeQuery(null, "PRAGMA user_version", { cursor ->
                    app.cash.sqldelight.db.QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else 0L)
                }, 0)
                .value ?: 0L
        val schemaVersion = Database.Schema.version
        if (currentVersion == 0L) {
            logger.info { "Creating database schema v$schemaVersion" }
            Database.Schema.create(driver)
            driver.execute(null, "PRAGMA user_version = $schemaVersion", 0)
        } else if (currentVersion < schemaVersion) {
            logger.info { "Migrating database $currentVersion -> $schemaVersion" }
            Database.Schema.migrate(driver, currentVersion, schemaVersion)
            driver.execute(null, "PRAGMA user_version = $schemaVersion", 0)
        }
        return Database(driver)
    }
}
