package com.meta.files.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SAF provider bound to one user-granted tree. Every resource is checked against
 * that exact tree before the ContentResolver is allowed to touch it.
 */
class SafStorageProvider(
    private val context: Context,
    private val treeUri: Uri
) : StorageProvider {
    private val resolver: ContentResolver = context.contentResolver
    private val treeDocumentId: String = DocumentsContract.getTreeDocumentId(treeUri)

    override val id = ProviderId("saf:${treeUri.authority}:$treeDocumentId")
    override val kind = ProviderKind.SAF

    fun rootLocation(displayName: String): StorageLocation {
        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)
        return StorageLocation(EntryRef(id, ResourceId(root.toString())), displayName, true)
    }

    private fun checkedDocument(ref: EntryRef): Uri {
        require(ref.providerId == id) { "Ресурс принадлежит другому хранилищу" }
        val uri = Uri.parse(ref.resourceId.value)
        require(uri.scheme == "content" && uri.authority == treeUri.authority) {
            "Некорректный URI документа"
        }
        require(DocumentsContract.isDocumentUri(context, uri)) { "URI не является документом SAF" }
        require(DocumentsContract.getTreeDocumentId(uri) == treeDocumentId) {
            "Документ находится вне выбранной папки"
        }
        return uri
    }

    private fun documentRef(documentId: String): EntryRef {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        return EntryRef(id, ResourceId(uri.toString()))
    }

    override suspend fun list(location: StorageLocation): StorageResult<List<FileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parent = checkedDocument(location.ref)
                val parentId = DocumentsContract.getDocumentId(parent)
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_FLAGS
                )
                val entries = mutableListOf<FileEntry>()
                resolver.query(children, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    val flagsCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idCol)
                        val name = cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: "Без названия"
                        val mime = cursor.getString(mimeCol)
                        val directory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val flags = if (flagsCol >= 0 && !cursor.isNull(flagsCol)) cursor.getLong(flagsCol) else 0L
                        val read = true // A persisted tree grant is required to construct this provider.
                        val write = Build.VERSION.SDK_INT >= 24 &&
                            flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE.toLong() != 0L
                        val caps = ProviderCapabilities(
                            canList = directory,
                            canRead = read && !directory,
                            canWrite = write,
                            canCreateDirectory = directory && (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE.toLong() != 0L),
                            canRename = flags and DocumentsContract.Document.FLAG_SUPPORTS_RENAME.toLong() != 0L,
                            canDelete = flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE.toLong() != 0L,
                            canOpen = !directory,
                            canShare = !directory
                        )
                        entries += FileEntry(
                            ref = documentRef(docId),
                            name = name,
                            kind = if (directory) EntryKind.DIRECTORY else EntryKind.FILE,
                            mimeType = mime,
                            sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).takeIf { it >= 0 } else null,
                            modifiedAtEpochMillis = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol).takeIf { it >= 0 } else null,
                            capabilities = caps
                        )
                    }
                } ?: error("SAF-провайдер не вернул список")
                StorageResult.Success(entries.sortedWith(compareBy<FileEntry>({ it.kind != EntryKind.DIRECTORY }, { it.name.lowercase() })))
            }.getOrElse { it.toStorageFailure("SAF_LIST_FAILED") }
        }

    override suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<StorageLocation> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateName(name)
                val parentUri = checkedDocument(parent.ref)
                val created = DocumentsContract.createDocument(
                    resolver, parentUri, DocumentsContract.Document.MIME_TYPE_DIR, name
                ) ?: error("SAF-провайдер не создал папку")
                val normalized = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri, DocumentsContract.getDocumentId(created)
                )
                StorageResult.Success(StorageLocation(
                    EntryRef(id, ResourceId(normalized.toString())), name, false
                ))
            }.getOrElse { it.toStorageFailure("SAF_CREATE_FAILED") }
        }

    override suspend fun rename(entry: EntryRef, newName: String): StorageResult<FileEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateName(newName)
                val source = checkedDocument(entry)
                require(DocumentsContract.getDocumentId(source) != treeDocumentId) { "Нельзя переименовать корень хранилища" }
                val renamed = DocumentsContract.renameDocument(resolver, source, newName)
                    ?: error("SAF-провайдер не поддерживает переименование")
                val normalized = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri, DocumentsContract.getDocumentId(renamed)
                )
                val mime = queryMime(resolver, normalized)
                StorageResult.Success(FileEntry(
                    EntryRef(id, ResourceId(normalized.toString())), newName,
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) EntryKind.DIRECTORY else EntryKind.FILE,
                    mimeType = mime,
                    capabilities = ProviderCapabilities(canList = mime == DocumentsContract.Document.MIME_TYPE_DIR, canRead = true, canWrite = true, canRename = true, canDelete = true, canOpen = mime != DocumentsContract.Document.MIME_TYPE_DIR, canShare = mime != DocumentsContract.Document.MIME_TYPE_DIR)
                ))
            }.getOrElse { it.toStorageFailure("SAF_RENAME_FAILED") }
        }

    override suspend fun delete(entry: EntryRef): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = checkedDocument(entry)
                require(DocumentsContract.getDocumentId(target) != treeDocumentId) { "Нельзя удалить корень выбранного хранилища" }
                check(DocumentsContract.deleteDocument(resolver, target)) { "SAF-провайдер не удалил документ" }
                StorageResult.Success(Unit)
            }.getOrElse { it.toStorageFailure("SAF_DELETE_FAILED") }
        }
}

/** Direct shared-storage adapter. It never accepts paths outside its configured volume root. */
class SharedStorageProvider(
    context: Context,
    rootDirectory: File
) : StorageProvider {
    private val root = rootDirectory.canonicalFile

    override val id = ProviderId("shared:${root.path}")
    override val kind = ProviderKind.SHARED

    fun rootLocation(displayName: String): StorageLocation =
        StorageLocation(EntryRef(id, ResourceId(root.path)), displayName, true)

    private fun checkedFile(ref: EntryRef): File {
        require(ref.providerId == id) { "Ресурс принадлежит другому хранилищу" }
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            throw SecurityException("Нет разрешения на доступ к общему хранилищу")
        }
        val file = File(ref.resourceId.value).canonicalFile
        require(file.path == root.path || file.path.startsWith(root.path + File.separator)) {
            "Путь находится вне корня этого тома"
        }
        return file
    }

    override suspend fun list(location: StorageLocation): StorageResult<List<FileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val folder = checkedFile(location.ref)
                require(folder.isDirectory) { "Это не папка" }
                val files = folder.listFiles() ?: throw SecurityException("Не удалось прочитать папку")
                val entries = files.map { file ->
                    val canonical = file.canonicalFile
                    require(canonical.path == root.path || canonical.path.startsWith(root.path + File.separator)) {
                        "Обнаружен элемент за пределами корня тома"
                    }
                    val directory = canonical.isDirectory
                    val mime = if (directory) DocumentsContract.Document.MIME_TYPE_DIR else
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(canonical.extension.lowercase())
                    FileEntry(
                        ref = EntryRef(id, ResourceId(canonical.path)),
                        name = canonical.name,
                        kind = if (directory) EntryKind.DIRECTORY else EntryKind.FILE,
                        mimeType = mime,
                        sizeBytes = if (canonical.isFile) canonical.length().takeIf { it >= 0 } else null,
                        modifiedAtEpochMillis = canonical.lastModified().takeIf { it >= 0 },
                        isHidden = canonical.isHidden,
                        capabilities = ProviderCapabilities(
                            canList = directory && canonical.canRead(),
                            canRead = canonical.isFile && canonical.canRead(),
                            canWrite = canonical.canWrite(),
                            canCreateDirectory = directory && canonical.canWrite(),
                            canRename = canonical.path != root.path && canonical.canWrite() && canonical.parentFile?.canWrite() == true,
                            canDelete = canonical.path != root.path && canonical.canWrite() && canonical.parentFile?.canWrite() == true,
                            canOpen = canonical.isFile && canonical.canRead(),
                            canShare = canonical.isFile && canonical.canRead()
                        )
                    )
                }
                StorageResult.Success(entries.sortedWith(compareBy<FileEntry>({ it.kind != EntryKind.DIRECTORY }, { it.name.lowercase() })))
            }.getOrElse { it.toStorageFailure("SHARED_LIST_FAILED") }
        }

    override suspend fun createDirectory(parent: StorageLocation, name: String): StorageResult<StorageLocation> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateName(name)
                val directory = checkedFile(parent.ref)
                require(directory.isDirectory && directory.canWrite()) { "Нет права записи в папку" }
                val created = File(directory, name)
                check(!created.exists() && created.mkdir()) { "Не удалось создать папку" }
                StorageResult.Success(StorageLocation(
                    EntryRef(id, ResourceId(created.canonicalPath)), name, false
                ))
            }.getOrElse { it.toStorageFailure("SHARED_CREATE_FAILED") }
        }

    override suspend fun rename(entry: EntryRef, newName: String): StorageResult<FileEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                validateName(newName)
                val source = checkedFile(entry)
                require(source.path != root.path) { "Нельзя переименовать корень тома" }
                val parent = source.parentFile ?: error("У элемента отсутствует родитель")
                require(source.exists() && source.canWrite() && parent.canWrite()) { "Нет права на переименование" }
                val target = File(parent, newName)
                require(!target.exists()) { "Элемент с таким именем уже существует" }
                check(source.renameTo(target)) { "Android не выполнил переименование" }
                val result = target.canonicalFile
                StorageResult.Success(FileEntry(
                    EntryRef(id, ResourceId(result.path)), result.name,
                    if (result.isDirectory) EntryKind.DIRECTORY else EntryKind.FILE,
                    mimeType = if (result.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR else MimeTypeMap.getSingleton().getMimeTypeFromExtension(result.extension.lowercase()),
                    sizeBytes = if (result.isFile) result.length().takeIf { it >= 0 } else null,
                    modifiedAtEpochMillis = result.lastModified().takeIf { it >= 0 },
                    isHidden = result.isHidden,
                    capabilities = ProviderCapabilities(canList = result.isDirectory, canRead = result.isFile && result.canRead(), canWrite = result.canWrite(), canCreateDirectory = result.isDirectory && result.canWrite(), canRename = result.canWrite() && parent.canWrite(), canDelete = result.canWrite() && parent.canWrite(), canOpen = result.isFile && result.canRead(), canShare = result.isFile && result.canRead())
                ))
            }.getOrElse { it.toStorageFailure("SHARED_RENAME_FAILED") }
        }

    override suspend fun delete(entry: EntryRef): StorageResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val target = checkedFile(entry)
                require(target.path != root.path) { "Нельзя удалить корень тома" }
                require(target.exists() && target.canWrite() && target.parentFile?.canWrite() == true) { "Нет права на удаление" }
                check(target.deleteRecursively()) { "Не удалось удалить элемент" }
                StorageResult.Success(Unit)
            }.getOrElse { it.toStorageFailure("SHARED_DELETE_FAILED") }
        }
}

/** Resolves a resource only through the provider that issued its EntryRef. */
class StorageProviderRegistry(providers: Collection<StorageProvider>) {
    private val byId = providers.associateBy { it.id }.also {
        require(it.size == providers.size) { "Provider IDs must be unique" }
    }

    fun providerFor(ref: EntryRef): StorageResult<StorageProvider> =
        byId[ref.providerId]?.let { StorageResult.Success(it) }
            ?: StorageResult.Failure("PROVIDER_NOT_FOUND", "Хранилище для ресурса не подключено")

    fun all(): List<StorageProvider> = byId.values.toList()
}

private fun validateName(name: String) {
    require(name.isNotBlank()) { "Имя не должно быть пустым" }
    require(name != "." && name != ".." && !name.contains('/') && !name.contains('\\')) {
        "Недопустимое имя"
    }
}

private fun Throwable.toStorageFailure(code: String): StorageResult.Failure =
    StorageResult.Failure(code, message ?: "Неизвестная ошибка", this)

private fun queryMime(resolver: ContentResolver, uri: Uri): String? =
    resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
