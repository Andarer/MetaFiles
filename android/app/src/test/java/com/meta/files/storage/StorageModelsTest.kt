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

    @Test fun registryResolvesOnlyTheOwningProvider() {
        val shared = FakeProvider(ProviderId("shared:primary"), ProviderKind.SHARED)
        val saf = FakeProvider(ProviderId("saf:tree"), ProviderKind.SAF)
        val registry = StorageProviderRegistry(listOf(shared, saf))

        val resolved = registry.providerFor(EntryRef(shared.id, ResourceId("/root/file")))
        assertTrue(resolved is StorageResult.Success)
        assertSame(shared, (resolved as StorageResult.Success).value)

        val missing = registry.providerFor(EntryRef(ProviderId("unknown"), ResourceId("opaque")))
        assertTrue(missing is StorageResult.Failure)
        assertEquals("PROVIDER_NOT_FOUND", (missing as StorageResult.Failure).code)
    }

    @Test fun registryRejectsDuplicateProviderIds() {
        val first = FakeProvider(ProviderId("duplicate"), ProviderKind.SHARED)
        val second = FakeProvider(ProviderId("duplicate"), ProviderKind.SAF)
        assertThrows(IllegalArgumentException::class.java) {
            StorageProviderRegistry(listOf(first, second))
        }
    }

    private class FakeProvider(
        override val id: ProviderId,
        override val kind: ProviderKind
    ) : StorageProvider {
        override suspend fun list(location: StorageLocation) = StorageResult.Success(emptyList<FileEntry>())
        override suspend fun createDirectory(parent: StorageLocation, name: String) =
            StorageResult.Failure("NOT_IMPLEMENTED", "Test provider")
        override suspend fun rename(entry: EntryRef, newName: String) =
            StorageResult.Failure("NOT_IMPLEMENTED", "Test provider")
        override suspend fun delete(entry: EntryRef) =
            StorageResult.Failure("NOT_IMPLEMENTED", "Test provider")
    }
}
