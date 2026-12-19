package com.hc05.companion

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hc05.companion.core.database.HcDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Room validates the schema when the DB opens, so a wrong hand-written MIGRATION_4_5 fails here instead of in the field. */
@RunWith(AndroidJUnit4::class)
class DbMigrationV5Test {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun tables(db: SupportSQLiteDatabase): Map<String, List<String>> {
        val out = linkedMapOf<String, List<String>>()
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' AND name != 'room_master_table' ORDER BY name").use { c ->
            while (c.moveToNext()) {
                val t = c.getString(0)
                out[t] = db.query("PRAGMA table_info(`$t`)").use { p -> buildList { while (p.moveToNext()) add("${p.getString(1)}:${p.getString(2)}:${p.getInt(3)}:${p.getInt(5)}") } } +
                    db.query("PRAGMA index_list(`$t`)").use { p -> buildList { while (p.moveToNext()) add("idx:${p.getString(1)}:${p.getInt(2)}") } }.filter { !it.contains("autoindex") }.sorted() +
                    db.query("PRAGMA foreign_key_list(`$t`)").use { p -> buildList { while (p.moveToNext()) add("fk:${p.getString(2)}:${p.getString(3)}:${p.getString(4)}:${p.getString(6)}") } }
            }
        }
        return out
    }

    @Test fun migrating_v4_to_v5_gives_the_same_schema_as_a_fresh_v5_database() {
        ctx.deleteDatabase("fresh_v5.db"); ctx.deleteDatabase("mig_v4.db")
        val fresh = Room.databaseBuilder(ctx, HcDatabase::class.java, "fresh_v5.db").build()
        fresh.openHelper.writableDatabase
        val freshTables = tables(fresh.openHelper.writableDatabase)
        fresh.close()

        // build a real v4 file: take the fresh schema minus the v5 tables, stamp version 4, then let Room migrate it
        val v5 = setOf("registered_devices", "trusted_devices", "transfer_messages", "transfer_attempts", "transfer_acknowledgements", "seen_messages", "sender_sequences", "relay_queue",
            "referral_records", "household_update_events", "follow_up_events", "conflict_records", "audit_events", "protocol_packages")
        ctx.getDatabasePath("fresh_v5.db").copyTo(ctx.getDatabasePath("mig_v4.db"), overwrite = true)
        val raw = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(ctx).name("mig_v4.db")
            .callback(object : SupportSQLiteOpenHelper.Callback(4) { override fun onCreate(db: SupportSQLiteDatabase) {} override fun onUpgrade(db: SupportSQLiteDatabase, o: Int, n: Int) {} override fun onDowngrade(db: SupportSQLiteDatabase, o: Int, n: Int) { db.version = 4 } }).build())
        raw.writableDatabase.apply {
            execSQL("PRAGMA foreign_keys=OFF")
            v5.forEach { execSQL("DROP TABLE IF EXISTS `$it`") }
            execSQL("UPDATE room_master_table SET identity_hash='stale' WHERE id=42")   // identity hash is rewritten by Room after migration
            version = 4
        }
        raw.close()
        val migrated = Room.databaseBuilder(ctx, HcDatabase::class.java, "mig_v4.db").addMigrations(HcDatabase.MIGRATION_4_5).build()
        val m = tables(migrated.openHelper.writableDatabase)
        migrated.close()
        assertTrue(v5.all { it in m })
        assertEquals(freshTables.toSortedMap().toString(), m.toSortedMap().toString())
        ctx.deleteDatabase("fresh_v5.db"); ctx.deleteDatabase("mig_v4.db")
    }
}
