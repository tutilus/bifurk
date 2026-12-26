package fr.bifurk.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Voyages, et identifiants uniques des trajets. Les trajets existants restent, hors de tout voyage. */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `journey` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uid` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, `archived` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_journey_uid` ON `journey` (`uid`)")
        db.execSQL("ALTER TABLE `trip` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `trip` ADD COLUMN `journey_id` INTEGER REFERENCES `journey`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL")
        db.execSQL("ALTER TABLE `trip` ADD COLUMN `journey_rank` INTEGER NOT NULL DEFAULT 0")
        // Même forme qu'un UUID de Java : 8-4-4-4-12 chiffres hexadécimaux, version 4.
        db.execSQL(
            "UPDATE `trip` SET `uid` = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || " +
                "substr(hex(randomblob(2)), 2) || '-a' || substr(hex(randomblob(2)), 2) || '-' || hex(randomblob(6)))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_trip_uid` ON `trip` (`uid`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_trip_journey_id` ON `trip` (`journey_id`)")
    }
}

/** Tracés importés, gardés avec leur trajet. */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `trip` ADD COLUMN `imported` INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trip_track` (`trip_id` INTEGER NOT NULL, `track` BLOB NOT NULL, PRIMARY KEY(`trip_id`), " +
                "FOREIGN KEY(`trip_id`) REFERENCES `trip`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

internal val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
