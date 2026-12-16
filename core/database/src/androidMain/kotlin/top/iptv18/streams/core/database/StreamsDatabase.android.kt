package top.iptv18.streams.core.database

import android.content.Context
import androidx.room.Room

/** Existing channels get the new numbering at once (new syncs number them the same way). */
val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("UPDATE channel SET number = sortOrder + 1")
    }
}

/** The app database on Android: system SQLite, same file and migrations as always. */
fun StreamsDatabase.Companion.create(context: Context): StreamsDatabase =
    Room.databaseBuilder(context.applicationContext, StreamsDatabase::class.java, StreamsDatabase.NAME).addMigrations(MIGRATION_5_6).build()