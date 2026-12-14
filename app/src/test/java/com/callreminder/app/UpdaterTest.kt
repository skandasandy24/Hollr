package com.callreminder.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun newerVersions() {
        assertTrue(Updater.newer("1.2", "1.1"))
        assertTrue(Updater.newer("1.10", "1.9"))
        assertTrue(Updater.newer("2.0", "1.99"))
        assertTrue(Updater.newer("1.1.1", "1.1"))
    }
    @Test fun sameOrOlder() {
        assertFalse(Updater.newer("1.1", "1.1"))
        assertFalse(Updater.newer("1.1", "1.2"))
        assertFalse(Updater.newer("1.9", "1.10"))
        assertFalse(Updater.newer("1.1", "1.1.0"))
    }
}
