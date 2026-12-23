package com.quietnext.android.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialSeedPolicyTest {
    @Test
    fun freshInstallRunsSeedOnce() {
        assertTrue(shouldRunInitialSeed(alreadySeeded = false, hasExistingData = false, welcomeSeen = false))
    }

    @Test
    fun completedSeedIsNeverRepeated() {
        assertFalse(shouldRunInitialSeed(alreadySeeded = true, hasExistingData = false, welcomeSeen = false))
        assertFalse(shouldRunInitialSeed(alreadySeeded = true, hasExistingData = false, welcomeSeen = true))
    }

    @Test
    fun existingLibrarySkipsSeedOnUpgrade() {
        assertFalse(shouldRunInitialSeed(alreadySeeded = false, hasExistingData = true, welcomeSeen = false))
    }

    @Test
    fun seenWelcomeSkipsSeedEvenWhenLibraryWasEmptied() {
        assertFalse(shouldRunInitialSeed(alreadySeeded = false, hasExistingData = false, welcomeSeen = true))
    }
}
