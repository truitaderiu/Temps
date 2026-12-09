package cat.temps.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import cat.temps.app.data.local.dao.ClimateNormalsDao
import cat.temps.app.data.local.dao.SavedCityDao
import cat.temps.app.data.local.dao.WeatherCacheDao
import cat.temps.app.data.local.dao.XemaStationDao
import cat.temps.app.data.local.entity.ClimateNormalsEntity
import cat.temps.app.data.local.entity.SavedCityEntity
import cat.temps.app.data.local.entity.WeatherCacheEntity
import cat.temps.app.data.local.entity.XemaStationEntity

@Database(
    entities = [
        SavedCityEntity::class,
        WeatherCacheEntity::class,
        XemaStationEntity::class,
        ClimateNormalsEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class TempsDatabase : RoomDatabase() {
    abstract fun savedCityDao(): SavedCityDao
    abstract fun weatherCacheDao(): WeatherCacheDao
    abstract fun xemaStationDao(): XemaStationDao
    abstract fun climateNormalsDao(): ClimateNormalsDao

    companion object {
        private const val DB_NAME = "temps_weather.db"

        /**
         * Preserves existing `saved_cities`, `weather_cache`, and `xema_stations` tables
         * while adding the 30-day `climate_normals` cache table introduced in V2.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `climate_normals` (
                        `gridKey` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `fetchedAtEpochSeconds` INTEGER NOT NULL,
                        PRIMARY KEY(`gridKey`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun create(context: Context): TempsDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TempsDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .build()
    }
}
