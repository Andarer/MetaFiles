package com.meta.files.storage

import org.junit.Assert.*
import org.junit.Test

class StorageModelsTest {
    @Test fun entryReferenceKeepsProviderAndOpaqueResourceIdSeparate() {
        val ref = EntryRef(ProviderId("saf-primary"), ResourceId("content://provider/tree/root/document/42"))
        assertEquals("saf-primary", ref.providerId.value)
        assertTrue(ref.resourceId.value.startsWith("content://"))
    }

    @Test fun capabilitiesAreExplicitAndDefaultToDenied() {
        val caps = ProviderCapabilities()
        assertFalse(caps.canDelete)
        assertFalse(caps.canCreateFrom)
        assertFalse(caps.canSearch)
    }

    @Test fun entryAllowsUnknownMetadataButRejectsNegativeSize() {
        val ref = EntryRef(ProviderId("shared-primary"), ResourceId("/storage/emulated/0"))
        val entry = FileEntry(ref, "photo.jpg", EntryKind.FILE)
        assertNull(entry.sizeBytes)
        assertNull(entry.modifiedAtEpochMillis)
        assertThrows(IllegalArgumentException::class.java) {
            FileEntry(ref, "bad.bin", EntryKind.FILE, sizeBytes = -1)
        }
    }

    @Test fun locationsRequireDisplayName() {
        val ref = EntryRef(ProviderId("saf-primary"), ResourceId("document:root"))
        assertThrows(IllegalArgumentException::class.java) {
            StorageLocation(ref, " ")
        }
    }
}
