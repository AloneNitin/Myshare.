package com.myshare.premium.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferResumeStoreTest {
    @Test fun acceptsZeroLengthPartial() {
        assertEquals(0L, TransferResumeStore.validatedOffset(0L, 100L))
    }

    @Test fun acceptsPartialAtExactExpectedSize() {
        assertEquals(100L, TransferResumeStore.validatedOffset(100L, 100L))
    }

    @Test fun acceptsPartialWithinExpectedSize() {
        assertEquals(42L, TransferResumeStore.validatedOffset(42L, 100L))
    }

    @Test fun rejectsPartialLargerThanExpectedFile() {
        assertNull(TransferResumeStore.validatedOffset(101L, 100L))
    }

    @Test fun rejectsNegativePartialLength() {
        assertNull(TransferResumeStore.validatedOffset(-1L, 100L))
    }

    @Test fun rejectsNegativeExpectedSize() {
        assertNull(TransferResumeStore.validatedOffset(0L, -1L))
    }
}
