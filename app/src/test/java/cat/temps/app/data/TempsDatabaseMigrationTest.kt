package cat.temps.app.data

import androidx.room.Entity
import androidx.sqlite.db.SupportSQLiteDatabase
import cat.temps.app.data.local.TempsDatabase
import cat.temps.app.data.local.entity.ClimateNormalsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class TempsDatabaseMigrationTest {

    @Test
    fun migration1To2_createsClimateNormalsTableAndPreservesSavedCities() {
        val migration = TempsDatabase.MIGRATION_1_2
        assertEquals(1, migration.startVersion)
        assertEquals(2, migration.endVersion)

        val executedSql = mutableListOf<String>()
        val fakeDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (sql != null) executedSql += sql
                    Unit
                }
                else -> defaultReturnValue(method.returnType)
            }
        } as SupportSQLiteDatabase

        migration.migrate(fakeDb)

        assertEquals(1, executedSql.size)
        val sql = executedSql.single()
        val normalized = sql.replace(Regex("\\s+"), " ").trim()

        // Must create `climate_normals` matching ClimateNormalsEntity annotation
        val entityAnnotation = ClimateNormalsEntity::class.java.getAnnotation(Entity::class.java)
        val tableName = entityAnnotation?.tableName ?: "climate_normals"
        assertTrue(
            "Expected CREATE TABLE IF NOT EXISTS `$tableName`, got: $normalized",
            normalized.contains("CREATE TABLE IF NOT EXISTS `$tableName`"),
        )
        assertTrue(normalized.contains("`gridKey` TEXT NOT NULL"))
        assertTrue(normalized.contains("`payloadJson` TEXT NOT NULL"))
        assertTrue(normalized.contains("`fetchedAtEpochSeconds` INTEGER NOT NULL"))
        assertTrue(normalized.contains("PRIMARY KEY(`gridKey`)"))

        // CRITICAL: Must NEVER drop, truncate, or delete existing `saved_cities`!
        val upperSql = normalized.uppercase()
        assertFalse("Migration must not DROP any table", upperSql.contains("DROP TABLE"))
        assertFalse("Migration must not DELETE from saved_cities", upperSql.contains("DELETE"))
        assertFalse("Migration must not touch saved_cities", upperSql.contains("SAVED_CITIES"))
    }

    private fun defaultReturnValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Double::class.javaPrimitiveType -> 0.0
        Float::class.javaPrimitiveType -> 0f
        else -> null
    }
}
