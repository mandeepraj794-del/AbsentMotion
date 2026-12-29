package app.automotion.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupNamesTest {
    @Test fun onlyTheAppsOwnWeeklyBackupsMayBeReplaced() {
        assertTrue(isWeeklyBackupName("AutoMotion-weekly-2026-10-22-1030.absbackup"))
        assertTrue(isWeeklyBackupName("AutoMotion-weekly-2026-10-22-1030 (1).absbackup"))
        assertFalse(isWeeklyBackupName("AutoMotion-weekly-2026-10-22-1030.absbackup copy.zip"))
        assertFalse(isWeeklyBackupName("AutoMotion-backup-2026-10-22-1030.absbackup"))
        assertFalse(isWeeklyBackupName("AutoMotion 20261022_101010.mp4"))
        assertFalse(isWeeklyBackupName("holiday.mp4"))
        assertFalse(isWeeklyBackupName(""))
        assertFalse(isWeeklyBackupName(null))
    }
}
