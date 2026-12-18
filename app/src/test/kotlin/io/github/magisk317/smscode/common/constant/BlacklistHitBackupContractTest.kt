package io.github.magisk317.smscode.common.constant

import io.github.magisk317.smscode.runtime.common.prefs.PrefValueType
import io.github.magisk317.smscode.runtime.common.prefs.SharedPreferenceKeys
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * The hit-log retention prefs travel inside the full DataStore backup
 * snapshot - there is no per-key export list to update - so the only ways
 * they can fail a round trip are a mis-typed restore coercion or an
 * accidental backup exclusion. Both are pinned here; the hit rows themselves
 * ride the database snapshot alongside the table that stores them.
 */
class BlacklistHitBackupContractTest {

    @Test
    fun `hit retention prefs restore with the declared types`() {
        assertEquals(
            PrefValueType.BOOLEAN,
            PrefRestoreTypeRegistry.typeOf(PrefConst.KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS),
        )
        assertEquals(
            PrefValueType.STRING,
            PrefRestoreTypeRegistry.typeOf(PrefConst.KEY_HISTORY_LIMIT_SMS_BLACKLIST_HIT),
        )
    }

    @Test
    fun `hit retention prefs are never excluded from the backup snapshot`() {
        assertFalse(PrefConst.KEY_ENABLE_SMS_BLACKLIST_HIT_RECORDS in SharedPreferenceKeys.BACKUP_EXCLUDED)
        assertFalse(PrefConst.KEY_HISTORY_LIMIT_SMS_BLACKLIST_HIT in SharedPreferenceKeys.BACKUP_EXCLUDED)
    }
}
