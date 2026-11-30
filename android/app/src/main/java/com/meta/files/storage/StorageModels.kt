package com.meta.files.storage

/**
 * Stable domain identifiers. The raw value is interpreted only by its owning provider:
 * SAF uses document/tree URIs; shared storage uses canonical filesystem paths.
 */
@JvmInline
value class ProviderId(val value: String) {
    init { require(value.isNotBlank()) { "Provider id must not be blank" } }
}

@JvmInline
value class ResourceId(val value: String) {
    init { require(value.isNotBlank()) { "Resource id must not be blank" } }
}

enum class ProviderKind { SAF, SHARED }

data class EntryRef(
    val providerId: ProviderId,
    val resourceId: ResourceId
)

data class StorageLocation(
    val ref: EntryRef,
    val displayName: String,
    val isRoot: Boolean = false
) {
    init { require(displayName.isNotBlank()) { "Location name must not be blank" } }
}

enum class EntryKind { FILE, DIRECTORY, UNKNOWN }

data class ProviderCapabilities(
    val canList: Boolean = false,
    val canRead: Boolean = false,
    val canWrite: Boolean = false,
    val canCreateDirectory: Boolean = false,
    val canRename: Boolean = false,
    val canDelete: Boolean = false,
    val canCopyOut: Boolean = false,
    val canCreateFrom: Boolean = false,
    val canOpen: Boolean = false,
    val canShare: Boolean = false,
    val canSearch: Boolean = false
)

data class FileEntry(
    val ref: EntryRef,
    val name: String,
    val kind: EntryKind,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val modifiedAtEpochMillis: Long? = null,
    val isHidden: Boolean = false,
    val capabilities: ProviderCapabilities = ProviderCapabilities()
) {
    init {
        require(name.isNotBlank()) { "Entry name must not be blank" }
        require(sizeBytes == null || sizeBytes >= 0L) { "Entry size cannot be negative" }
        require(modifiedAtEpochMillis == null || modifiedAtEpochMillis >= 0L) {
            "Modification time cannot be negative"
        }
    }
}

sealed interface StorageResult<out T> {
    data class Success<T>(val value: T) : StorageResult<T>
    data class Failure(val code: String, val message: String, val cause: Throwable? = null) : StorageResult<Nothing> {
        init {
            require(code.isNotBlank()) { "Failure code must not be blank" }
            require(message.isNotBlank()) { "Failure message must not be blank" }
        }
    }
}

/**
 * Provider contract for the domain layer. Implementations must enforce their own
 * platform permissions and validate provider-specific resource IDs at every boundary.
 * Methods are suspending so slow providers never need to block the WebView/UI thread.
 */
interface StorageProvider {
    val id: ProviderId
    val kind: ProviderKind

    suspend fun list(location: StorageLocation): StorageResult<List<FileEntry>>
    suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<StorageLocation>
    suspend fun rename(entry: EntryRef, newName: String): StorageResult<FileEntry>
    suspend fun delete(entry: EntryRef): StorageResult<Unit>
}
