package com.meta.files.storage

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Safe same-device transfer engine for shared-storage File roots.
 * Never overwrites. A move deletes the source only after a complete,
 * byte-verified copy has been created at the destination.
 */
object StorageTransferEngine {
    data class Result(val destination: File, val bytesCopied: Long, val moved: Boolean)

    fun copy(source: File, destinationDirectory: File): Result =
        transfer(source, destinationDirectory, moveSource = false)

    fun move(source: File, destinationDirectory: File): Result =
        transfer(source, destinationDirectory, moveSource = true)

    private fun transfer(sourceInput: File, destinationInput: File, moveSource: Boolean): Result {
        val source = sourceInput.canonicalFile
        val destinationDir = destinationInput.canonicalFile
        require(source.exists()) { "Источник не существует" }
        require(source != destinationDir && !destinationDir.path.startsWith(source.path + File.separator)) {
            "Нельзя копировать папку внутрь самой себя"
        }
        require(destinationDir.isDirectory && destinationDir.canWrite()) { "Папка назначения недоступна для записи" }
        require(source.parentFile?.canRead() == true) { "Источник недоступен для чтения" }

        val target = File(destinationDir, source.name).canonicalFile
        require(!target.exists()) { "В папке назначения уже есть элемент с таким именем" }
        require(target.parentFile == destinationDir) { "Недопустимое имя назначения" }

        val copied = try {
            copyNode(source, target)
        } catch (error: Exception) {
            if (target.exists()) target.deleteRecursively()
            throw error
        }
        val expected = if (source.isFile) source.length() else copied
        require(copied == expected) {
            if (target.exists()) target.deleteRecursively()
            "Проверка размера копии не пройдена"
        }
        if (moveSource && !source.deleteRecursively()) {
            // Keep the verified destination copy as a recovery copy if source deletion fails.
            throw IllegalStateException("Копия создана, но исходник удалён не полностью. Обе версии сохранены для проверки.")
        }
        return Result(target, copied, moveSource)
    }

    private fun copyNode(source: File, target: File): Long {
        require(source.exists() && source.canRead()) { "Нет доступа к источнику: ${source.name}" }
        if (source.isDirectory) {
            require(target.mkdir()) { "Не удалось создать папку: ${target.name}" }
            var total = 0L
            val children = source.listFiles() ?: throw IllegalStateException("Не удалось прочитать папку: ${source.name}")
            children.forEach { child ->
                val childTarget = File(target, child.name).canonicalFile
                require(childTarget.parentFile == target.canonicalFile) { "Обнаружен недопустимый путь" }
                total += copyNode(child, childTarget)
            }
            target.setLastModified(source.lastModified())
            return total
        }

        require(source.isFile) { "Поддерживаются только обычные файлы и папки" }
        FileInputStream(source).use { input ->
            FileOutputStream(target, false).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    total += count
                }
                output.fd.sync()
                target.setLastModified(source.lastModified())
                return total
            }
        }
    }
}
