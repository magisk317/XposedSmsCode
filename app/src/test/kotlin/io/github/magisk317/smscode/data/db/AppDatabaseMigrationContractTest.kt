package io.github.magisk317.smscode.data.db

import io.github.magisk317.smscode.projectFile
import io.github.magisk317.smscode.projectPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pure-JVM safety net for [AppDatabase] schema surgery.
 *
 * The instrumented AppDatabaseMigrationTest retired with the obsolete
 * androidTest wiring on 2026-05-14, which left the v24→v25 one-shot surgery
 * (drop the forwarding tables, strip sms_msg forward_* columns, shrink
 * app_info) and the v25→v26 blacklist table without any regression net.
 * Following the AppDatabaseMigrationContractTest precedent in MiPush, this
 * test reads AppDatabase.kt and the exported schema JSONs as text: it pins
 * the version chain, the addMigrations registration, the exact surgery SQL of
 * the recent versions, and the current entity snapshot against the exported
 * schema — all on the JVM, no Robolectric, no emulator.
 */
class AppDatabaseMigrationContractTest {

    @Test
    fun `database declares the pinned version and entity snapshot`() {
        assertTrue(APP_DATABASE_SOURCE.contains("], version = $DECLARED_VERSION, exportSchema = true"))
        val entitiesBlock = APP_DATABASE_SOURCE
            .substringAfter("@Database(entities = [")
            .substringBefore("], version =")
        val entities = Regex("""(\w+)::class""").findAll(entitiesBlock)
            .map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf(
                "SmsCodeRule", "SmsMsg", "AppInfo", "AutoInputEvent", "SmsBlacklistHit",
            ),
            entities,
            "Entity changes must be reconciled with the exported schema in this test",
        )
    }

    @Test
    fun `migration chain covers every adjacent version pair up to the schema`() {
        val declarations = declarations()
        assertEquals(DECLARED_VERSION - 1, declarations.size, "one migration per adjacent pair")
        assertEquals(
            (1 until DECLARED_VERSION).map { it to it + 1 }.toSet(),
            declarations.map { it.start to it.end }.toSet(),
            "The chain must be gapless from v1 to v$DECLARED_VERSION",
        )
        declarations.forEach { declaration ->
            assertEquals(
                declaration.start to declaration.end,
                declaration.from to declaration.to,
                "${declaration.name} val name disagrees with its constructor",
            )
        }
    }

    @Test
    fun `every declared migration is registered exactly once`() {
        val defined = declarations().map { it.name }.toSet()
        val registered = Regex("""MIGRATION_(\d+)_(\d+),""").findAll(ADD_MIGRATIONS_BLOCK)
            .map { "MIGRATION_${it.groupValues[1]}_${it.groupValues[2]}" }
            .toList()
        assertEquals(defined.size, registered.size, "addMigrations must list each migration once")
        assertEquals(defined, registered.toSet(), "addMigrations must match the declared migrations")
    }

    @Test
    fun `v25 one-shot surgery drops the forwarding and legacy rule tables`() {
        val block = migrationBlock("MIGRATION_24_25")
        listOf(
            "DROP TABLE IF EXISTS `notify_route_rule`",
            "DROP TABLE IF EXISTS `forward_filter_rule`",
            "DROP TABLE IF EXISTS `Rule`",
            "DROP TABLE IF EXISTS `Sender`",
        ).forEach { drop ->
            assertTrue(block.contains(drop), "v25 surgery lost SQL: $drop")
        }
        // app_info rebuilds down to the entity columns only.
        assertTrue(block.contains("CREATE TABLE IF NOT EXISTS `app_info_new`"))
        assertFalse(block.contains("`forwarding`"), "v25 app_info must not keep forwarding")
        assertFalse(block.contains("`notify_template`"), "v25 app_info must not keep notify_template")
        // sms_msg rebuilds without the forward_* columns; the strip happens
        // nowhere else, so pin it here instead of on the never-shipped v27.
        listOf("forward_status", "forward_target", "forward_message", "forward_time").forEach { column ->
            assertFalse(block.contains("`$column`"), "v25 sms_msg rebuild must strip $column")
        }
    }

    @Test
    fun `v25 rebuild preserves sms_msg rows and recreates its indices`() {
        val block = migrationBlock("MIGRATION_24_25")
        assertTrue(block.contains("INSERT INTO `sms_msg_new`"))
        assertTrue(block.contains("FROM `sms_msg`"))
        assertTrue(block.contains("ALTER TABLE `sms_msg_new` RENAME TO `sms_msg`"))
        listOf(
            "index_sms_msg_sender_body_date_msg_type",
            "index_sms_msg_pkg_type_channel_date",
            "index_sms_msg_type_session_key",
        ).forEach { index ->
            assertTrue(block.contains(index), "v25 must recreate index $index")
        }
    }

    @Test
    fun `v26 adds the shared blacklist audit table and indices`() {
        val block = migrationBlock("MIGRATION_25_26")
        assertTrue(block.contains("CREATE TABLE IF NOT EXISTS `sms_blacklist_hit`"))
        assertTrue(block.contains("index_sms_blacklist_hit_created_at"))
        assertTrue(block.contains("index_sms_blacklist_hit_event_source"))
    }

    @Test
    fun `shipped migrations stay append-only historical record`() {
        // Schema surgery must land as a NEW migration; editing a shipped one
        // silently breaks devices that already ran it. Pin one anchor per
        // risky era so an in-flight surgery edits the tail, not the past.
        assertTrue(
            migrationBlock("MIGRATION_3_4").contains(
                "ALTER TABLE sms_msg ADD COLUMN forward_status INTEGER NOT NULL DEFAULT 0",
            ),
        )
        assertTrue(
            migrationBlock("MIGRATION_16_17").contains("CREATE TABLE IF NOT EXISTS forward_filter_rule"),
        )
        val heal = migrationBlock("MIGRATION_23_24")
        assertTrue(heal.contains("PRAGMA defer_foreign_keys = TRUE"))
        assertTrue(heal.contains("stageTable(db, \"Rule\")"))
        // The healing rebuild in v23→v24 still carries the forward_* columns;
        // only the v25 surgery may remove them.
        assertTrue(heal.contains("`forward_status` INTEGER NOT NULL"))
    }

    @Test
    fun `exported v26 schema agrees with the entities and the surgery`() {
        assertEquals(
            setOf("sms_code_rule", "sms_msg", "app_info", "auto_input_event", "sms_blacklist_hit"),
            Regex(""""tableName": "([^"]+)"""").findAll(SCHEMA_JSON).map { it.groupValues[1] }.toSet(),
        )
        assertTrue(SCHEMA_JSON.contains(""""version": $DECLARED_VERSION"""))
        listOf("forward_filter_rule", "notify_route_rule").forEach { table ->
            assertFalse(SCHEMA_JSON.contains(""""tableName": "$table""""), "$table is back in the schema")
        }
        val smsMsgSlice = schemaEntitySlice("sms_msg")
        listOf("forward_status", "forward_target", "forward_message", "forward_time").forEach { column ->
            assertFalse(smsMsgSlice.contains(column), "sms_msg snapshot must not carry $column")
        }
    }

    @Test
    fun `exported schema files exist up to the declared version and stop there`() {
        val versions = projectPath(SCHEMA_DIR)
            .listFiles()
            .orEmpty()
            .mapNotNull { it.name.removeSuffix(".json").toIntOrNull() }
            .sorted()
        assertEquals(
            (DECLARED_VERSION - EXPORTED_SCHEMA_WINDOW + 1..DECLARED_VERSION).toSet(),
            versions.toSet(),
            "A new schema version must arrive with a migration and this test's update",
        )
    }

    @Test
    fun `distribution flavors share exactly one database definition`() {
        // play/github must not fork the schema: runtime carries no
        // distribution flavor source sets and AppDatabase.kt exists once.
        val runtimeSourceSets = projectPath("runtime/src").listFiles().orEmpty()
            .mapTo(mutableSetOf()) { it.name }
        assertTrue(
            runtimeSourceSets.intersect(setOf("github", "play")).isEmpty(),
            "runtime gained distribution flavor source sets: $runtimeSourceSets",
        )
        val definitions = projectPath("runtime/src").walkTopDown().filter { it.name == "AppDatabase.kt" }.toList() +
            projectPath("app/src/main").walkTopDown().filter { it.name == "AppDatabase.kt" }.toList()
        assertEquals(1, definitions.size, "AppDatabase.kt must exist exactly once: $definitions")
    }

    private class Declaration(
        val name: String,
        val start: Int,
        val end: Int,
        val from: Int,
        val to: Int,
        val offset: Int,
    )

    private fun declarations(): List<Declaration> =
        Regex(
            """private val MIGRATION_(\d+)_(\d+) = object : androidx\.room\.migration\.Migration\((\d+), (\d+)\)""",
        ).findAll(APP_DATABASE_SOURCE).map { match ->
            Declaration(
                name = "MIGRATION_${match.groupValues[1]}_${match.groupValues[2]}",
                start = match.groupValues[1].toInt(),
                end = match.groupValues[2].toInt(),
                from = match.groupValues[3].toInt(),
                to = match.groupValues[4].toInt(),
                offset = match.range.first,
            )
        }.toList()

    /** Source text of one migration, from its val up to the next declaration. */
    private fun migrationBlock(name: String): String {
        val ordered = declarations().sortedBy { it.offset }
        val index = ordered.indexOfFirst { it.name == name }
        check(index >= 0) { "No migration declared named $name" }
        val stop = ordered.getOrNull(index + 1)?.offset
            ?: APP_DATABASE_SOURCE.indexOf("private fun rebuildTable").also { check(it >= 0) }
        return APP_DATABASE_SOURCE.substring(ordered[index].offset, stop)
    }

    /** JSON slice of one exported entity, from its tableName up to the next. */
    private fun schemaEntitySlice(tableName: String): String {
        val marker = """"tableName": "$tableName""""
        val start = SCHEMA_JSON.indexOf(marker)
        check(start >= 0) { "Exported schema has no table $tableName" }
        val next = SCHEMA_JSON.indexOf(""""tableName":""", start + marker.length)
        return if (next >= 0) SCHEMA_JSON.substring(start, next) else SCHEMA_JSON.substring(start)
    }

    companion object {
        private const val DECLARED_VERSION = 26
        private const val EXPORTED_SCHEMA_WINDOW = 4
        private const val SCHEMA_DIR =
            "runtime/schemas/io.github.magisk317.smscode.data.db.AppDatabase"

        private val APP_DATABASE_SOURCE: String = projectFile(
            "runtime/src/main/kotlin/io/github/magisk317/smscode/data/db/AppDatabase.kt",
        ).readText()

        private val SCHEMA_JSON: String =
            projectFile("$SCHEMA_DIR/$DECLARED_VERSION.json").readText()

        private val ADD_MIGRATIONS_BLOCK: String = APP_DATABASE_SOURCE
            .substringAfter(".addMigrations(")
            .substringBefore("enableMultiInstanceInvalidation")
    }
}
