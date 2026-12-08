package com.myshare.premium.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryStoreTest {
    @Test fun keepsRequestedTimestampWhenItIsNewer() {
        assertEquals(200L, uniqueHistoryTimestamp(200L, listOf(100L, 150L)))
    }

    @Test fun advancesTimestampWhenTwoTransfersShareAMillisecond() {
        assertEquals(101L, uniqueHistoryTimestamp(100L, listOf(100L)))
    }

    @Test fun advancesPastSeveralExistingTimestamps() {
        assertEquals(103L, uniqueHistoryTimestamp(100L, listOf(100L, 101L, 102L)))
    }

    @Test fun handlesLegacyDuplicateTimestamps() {
        assertEquals(102L, uniqueHistoryTimestamp(100L, listOf(100L, 100L, 101L)))
    }

    @Test fun repairsLegacyDuplicatesWithoutMovingOlderRowsAhead() {
        val newest = uniqueHistoryTimestampPreservingOrder(200L, emptyList())
        val older = uniqueHistoryTimestampPreservingOrder(100L, listOf(newest))
        assertEquals(200L, newest)
        assertEquals(100L, older)
    }

    @Test fun makesLegacyDuplicateTimestampUniqueBelowOriginal() {
        assertEquals(99L, uniqueHistoryTimestampPreservingOrder(100L, listOf(100L)))
    }
}
