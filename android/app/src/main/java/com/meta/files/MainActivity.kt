package com.meta.files

import android.app.Activity
import android.os.Environment
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private val pickFolderRequest = 4101
    private var selectedTreeUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTreeUri = getPreferences(MODE_PRIVATE).getString(PREF_TREE_URI, null)?.let(Uri::parse)

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): android.webkit.WebResourceResponse? {
                    return assetLoader.shouldInterceptRequest(request.url)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return request.url.host != ASSET_HOST
                }
            }
            webChromeClient = WebChromeClient()
            addJavascriptInterface(NativeBridge(), "MetaFilesNative")
        }
        setContentView(webView)
        webView.loadUrl(ASSET_URL)
    }

    inner class NativeBridge {
        @JavascriptInterface
        fun getStorageInfo(): String { return try {
            val access=Build.VERSION.SDK_INT<30 || Environment.isExternalStorageManager()
            val volumes=JSONArray();val seen=HashSet<String>();val primary=Environment.getExternalStorageDirectory()
            val candidates=ArrayList<Pair<File,Boolean>>();candidates.add(Pair(primary,false))
            getExternalFilesDirs(null).filterNotNull().forEach{d->val root=File(d.absolutePath.substringBefore("/Android/data/"));if(root.exists()&&root.absolutePath!=primary.absolutePath)candidates.add(Pair(root,true))}
            candidates.forEach{(root,removable)->if(root.exists()&&seen.add(root.absolutePath)){val st=StatFs(root.absolutePath);volumes.put(JSONObject().put("name",if(removable)"SD-карта" else "Внутренняя память").put("path",root.canonicalPath).put("removable",removable).put("total",st.totalBytes).put("free",st.availableBytes))}}
            JSONObject().put("ok",true).put("hasAccess",access).put("volumes",volumes).toString()
        }catch(e:Exception){errorJson("STORAGE_INFO_FAILED",e)} }
        @JavascriptInterface fun requestAllFilesAccess(){runOnUiThread{if(Build.VERSION.SDK_INT>=30&&!Environment.isExternalStorageManager())startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+packageName)))}}
        private fun storageRoots(): List<File> {
            val roots = LinkedHashMap<String, File>()
            val primary = Environment.getExternalStorageDirectory().canonicalFile
            roots[primary.path] = primary
            getExternalFilesDirs(null).filterNotNull().forEach { dir ->
                val marker = File.separator + "Android" + File.separator + "data" + File.separator
                val raw = dir.absolutePath.substringBefore(marker)
                try {
                    val root = File(raw).canonicalFile
                    if (root.exists()) roots[root.path] = root
                } catch (_: Exception) { }
            }
            return roots.values.toList()
        }

        /**
         * Accept only document URIs granted through the folder tree selected by the user.
         * A content:// URI from another provider/tree must never be trusted just because
         * it was passed through the JavaScript bridge.
         */
        private fun requireSelectedTreeDocument(uriString: String): Uri {
            val tree = selectedTreeUri
                ?: throw IllegalStateException("Сначала подключите папку")
            val uri = Uri.parse(uriString)
            if (uri.scheme != "content" || uri.authority != tree.authority ||
                !DocumentsContract.isDocumentUri(this@MainActivity, uri)
            ) {
                throw SecurityException("Документ не принадлежит подключённому хранилищу")
            }
            val selectedTreeId = DocumentsContract.getTreeDocumentId(tree)
            val requestedTreeId = DocumentsContract.getTreeDocumentId(uri)
            if (requestedTreeId != selectedTreeId) {
                throw SecurityException("Документ находится вне выбранной папки")
            }
            return uri
        }

        private fun resolveStorageFile(path: String): File {
            if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                throw SecurityException("Сначала разрешите управление всеми файлами в настройках Android")
            }
            val file = File(path).canonicalFile
            val allowed = storageRoots().any { root ->
                file.path == root.path || file.path.startsWith(root.path + File.separator)
            }
            if (!allowed) throw SecurityException("Путь находится вне доступного общего хранилища")
            return file
        }

        @JavascriptInterface
        fun listStoragePath(path: String): String = try {
            val folder = resolveStorageFile(path)
            if (!folder.isDirectory) throw IllegalArgumentException("Это не папка")
            val entries = folder.listFiles() ?: throw SecurityException("Android не разрешил прочитать эту папку")
            val items = JSONArray()
            entries.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })).forEach { file ->
                val ext = file.extension.lowercase()
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: ""
                items.put(JSONObject()
                    .put("name", file.name)
                    .put("path", file.canonicalPath)
                    .put("dir", file.isDirectory)
                    .put("size", if (file.isFile) file.length() else 0L)
                    .put("modified", file.lastModified())
                    .put("mime", mime)
                    .put("hidden", file.isHidden)
                    .put("readable", file.canRead())
                    .put("writable", file.canWrite()))
            }
            JSONObject().put("ok", true).put("path", folder.path)
                .put("parent", folder.parent ?: "").put("items", items).toString()
        } catch (e: Exception) { errorJson("STORAGE_LIST_FAILED", e) }

        @JavascriptInterface
        fun createStorageDirectory(parentPath: String, name: String): String = try {
            requireValidName(name)
            val parent = resolveStorageFile(parentPath)
            if (!parent.isDirectory || !parent.canWrite()) throw SecurityException("Нет права записи в эту папку")
            val created = File(parent, name)
            if (created.exists() || !created.mkdir()) throw IllegalStateException("Не удалось создать папку")
            JSONObject().put("ok", true).put("path", created.canonicalPath).toString()
        } catch (e: Exception) { errorJson("STORAGE_CREATE_FAILED", e) }

        @JavascriptInterface
        fun renameStorageEntry(path: String, newName: String): String = try {
            requireValidName(newName)
            val source = resolveStorageFile(path)
            val parent = source.parentFile ?: throw SecurityException("Нельзя переименовать корень накопителя")
            val target = File(parent, newName)
            if (!source.exists() || !source.canWrite() || !parent.canWrite()) throw SecurityException("Нет права на изменение")
            if (target.exists()) throw IllegalStateException("Элемент с таким именем уже существует")
            if (!source.renameTo(target)) throw IllegalStateException("Android не выполнил переименование")
            JSONObject().put("ok", true).put("path", target.canonicalPath).toString()
        } catch (e: Exception) { errorJson("STORAGE_RENAME_FAILED", e) }

        @JavascriptInterface
        fun deleteStorageEntry(path: String): String = try {
            val target = resolveStorageFile(path)
            if (storageRoots().any { it.path == target.path }) throw SecurityException("Нельзя удалить корень накопителя")
            if (!target.exists() || !target.canWrite() || target.parentFile?.canWrite() != true) throw SecurityException("Нет права на удаление")
            if (!target.deleteRecursively()) throw IllegalStateException("Не удалось удалить элемент")
            JSONObject().put("ok", true).toString()
        } catch (e: Exception) { errorJson("STORAGE_DELETE_FAILED", e) }

        @JavascriptInterface
        fun copyStorageEntry(sourcePath: String, destinationDirectoryPath: String): String = try {
            val source = resolveStorageFile(sourcePath)
            val destination = resolveStorageFile(destinationDirectoryPath)
            val result = com.meta.files.storage.StorageTransferEngine.copy(source, destination)
            JSONObject().put("ok", true)
                .put("path", result.destination.canonicalPath)
                .put("bytesCopied", result.bytesCopied)
                .put("operation", "copy").toString()
        } catch (e: Exception) { errorJson("COPY_FAILED", e) }

        @JavascriptInterface
        fun moveStorageEntry(sourcePath: String, destinationDirectoryPath: String): String = try {
            val source = resolveStorageFile(sourcePath)
            val destination = resolveStorageFile(destinationDirectoryPath)
            val result = com.meta.files.storage.StorageTransferEngine.move(source, destination)
            JSONObject().put("ok", true)
                .put("path", result.destination.canonicalPath)
                .put("bytesCopied", result.bytesCopied)
                .put("operation", "move").toString()
        } catch (e: Exception) { errorJson("MOVE_FAILED", e) }

        @JavascriptInterface
        fun openStorageFile(path: String): String = try {
            val file = resolveStorageFile(path)
            if (!file.isFile || !file.canRead()) throw SecurityException("Файл недоступен для чтения")
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.provider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runOnUiThread {
                try { startActivity(intent) }
                catch (_: ActivityNotFoundException) {
                    webView.evaluateJavascript("window.nativeToast('Не найдено приложение для открытия этого типа файла')", null)
                }
            }
            JSONObject().put("ok", true).toString()
        } catch (e: Exception) { errorJson("STORAGE_OPEN_FAILED", e) }

        @JavascriptInterface
        fun shareStorageFile(path: String): String = try {
            val file = resolveStorageFile(path)
            if (!file.isFile || !file.canRead()) throw SecurityException("Файл недоступен для чтения")
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runOnUiThread { startActivity(Intent.createChooser(intent, "Поделиться файлом")) }
            JSONObject().put("ok", true).toString()
        } catch (e: Exception) { errorJson("STORAGE_SHARE_FAILED", e) }
        @JavascriptInterface
        fun getLastFolder(): String {
            val tree = selectedTreeUri
                ?: return JSONObject().put("ok", true).put("uri", "").put("name", "").toString()
            return try {
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
                JSONObject()
                    .put("ok", true)
                    .put("uri", rootDoc.toString())
                    .put("name", queryDisplayName(rootDoc) ?: rootId.substringAfterLast(':').ifBlank { "Хранилище" })
                    .toString()
            } catch (e: Exception) {
                errorJson("RESTORE_FAILED", e)
            }
        }

        @JavascriptInterface
        fun pickFolder() {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, pickFolderRequest)
            }
        }

        @JavascriptInterface
        fun listDirectory(documentUri: String): String {
            return try {
                val doc = requireSelectedTreeDocument(documentUri)
                val tree = selectedTreeUri ?: throw IllegalStateException("Сначала подключите папку")
                val documentId = DocumentsContract.getDocumentId(doc)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                )
                val items = JSONArray()
                contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(idCol)
                        val name = cursor.getString(nameCol) ?: "Без названия"
                        val mime = cursor.getString(mimeCol) ?: ""
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val itemUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        val item = JSONObject()
                            .put("name", name)
                            .put("dir", isDir)
                            .put("uri", itemUri.toString())
                            .put("mime", mime)
                        if (sizeCol >= 0 && !cursor.isNull(sizeCol)) item.put("sizeBytes", cursor.getLong(sizeCol))
                        if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) item.put("modified", cursor.getLong(modifiedCol))
                        items.put(item)
                    }
                } ?: throw IllegalStateException("Хранилище не вернуло список файлов")
                JSONObject().put("ok", true).put("items", items).toString()
            } catch (e: Exception) {
                errorJson("LIST_FAILED", e)
            }
        }

        @JavascriptInterface
        fun createDirectory(parentUri: String, name: String): String {
            return try {
                requireValidName(name)
                val uri = DocumentsContract.createDocument(
                    contentResolver, requireSelectedTreeDocument(parentUri),
                    DocumentsContract.Document.MIME_TYPE_DIR, name
                ) ?: throw IllegalStateException("Провайдер не создал папку")
                JSONObject().put("ok", true).put("uri", uri.toString()).toString()
            } catch (e: Exception) { errorJson("CREATE_FAILED", e) }
        }

        @JavascriptInterface
        fun rename(documentUri: String, newName: String): String {
            return try {
                requireValidName(newName)
                val uri = DocumentsContract.renameDocument(contentResolver, requireSelectedTreeDocument(documentUri), newName)
                    ?: throw IllegalStateException("Провайдер не поддерживает переименование")
                JSONObject().put("ok", true).put("uri", uri.toString()).toString()
            } catch (e: Exception) { errorJson("RENAME_FAILED", e) }
        }

        @JavascriptInterface
        fun deleteDocument(documentUri: String): String {
            return try {
                val deleted = DocumentsContract.deleteDocument(contentResolver, requireSelectedTreeDocument(documentUri))
                if (!deleted) throw IllegalStateException("Провайдер не удалил документ")
                JSONObject().put("ok", true).toString()
            } catch (e: Exception) { errorJson("DELETE_FAILED", e) }
        }

        @JavascriptInterface
        fun openDocument(documentUri: String, mimeType: String): String {
            return try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(requireSelectedTreeDocument(documentUri), mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread {
                    try { startActivity(intent) }
                    catch (_: ActivityNotFoundException) {
                        webView.evaluateJavascript("window.nativeToast('Не найдено приложение для открытия файла')", null)
                    }
                }
                JSONObject().put("ok", true).toString()
            } catch (e: Exception) { errorJson("OPEN_FAILED", e) }
        }
        @JavascriptInterface
        fun shareDocument(documentUri: String, mimeType: String): String {
            return try {
                val uri = requireSelectedTreeDocument(documentUri)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType.ifBlank { "*/*" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runOnUiThread {
                    startActivity(Intent.createChooser(intent, "Поделиться файлом"))
                }
                JSONObject().put("ok", true).toString()
            } catch (e: Exception) { errorJson("SHARE_FAILED", e) }
        }

    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickFolderRequest && resultCode == RESULT_OK) {
            val tree = data?.data ?: return
            val flags = data.flags and (
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            try {
                contentResolver.takePersistableUriPermission(tree, flags)
                selectedTreeUri = tree
                getPreferences(MODE_PRIVATE).edit().putString(PREF_TREE_URI, tree.toString()).apply()
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
                val name = queryDisplayName(rootDoc) ?: rootId.substringAfterLast(':').ifBlank { "Хранилище" }
                val js = "window.onFolderSelected(${JSONObject.quote(rootDoc.toString())}, ${JSONObject.quote(name)});"
                webView.post { webView.evaluateJavascript(js, null) }
            } catch (e: Exception) {
                val js = "window.onNativeError(${JSONObject.quote("Не удалось сохранить доступ: " + (e.message ?: "ошибка"))});"
                webView.post { webView.evaluateJavascript(js, null) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.post { webView.evaluateJavascript("if(window.page==='devices' || document.getElementById('devicesScreen')?.style.display==='block'){window.loadDevices && window.loadDevices()}", null) }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        webView.evaluateJavascript(
            "window.handleAndroidBack && window.handleAndroidBack()",
            null
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun requireValidName(name: String) {
        require(name.isNotBlank()) { "Имя не должно быть пустым" }
        require(name != "." && name != ".." && !name.contains('/') && !name.contains('\\')) {
            "Недопустимое имя"
        }
    }

    private fun errorJson(code: String, e: Exception): String =
        JSONObject().put("ok", false).put("errorCode", code)
            .put("message", e.message ?: "Неизвестная ошибка").toString()

    companion object {
        private const val PREF_TREE_URI = "tree_uri"
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val ASSET_URL = "https://appassets.androidplatform.net/assets/index.html"
    }
}
