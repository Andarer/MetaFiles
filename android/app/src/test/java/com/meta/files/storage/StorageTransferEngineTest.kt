package com.meta.files.storage

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StorageTransferEngineTest {
    @Test fun copiesDirectoryTreeAndPreservesContents() {
        val root = createTempDir(prefix = "metafiles-copy-")
        try {
            val source = File(root, "source").apply { mkdir() }
            File(source, "nested").mkdir()
            File(source, "hello.txt").writeText("MetaFiles")
            File(source, "nested/data.bin").writeBytes(byteArrayOf(1, 2, 3, 4))
            val destination = File(root, "destination").apply { mkdir() }

            val result = StorageTransferEngine.copy(source, destination)

            assertEquals("source", result.destination.name)
            assertEquals("MetaFiles", File(result.destination, "hello.txt").readText())
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), File(result.destination, "nested/data.bin").readBytes())
            assertTrue(source.exists())
            assertEquals(13L, result.bytesCopied)
        } finally { root.deleteRecursively() }
    }

    @Test fun refusesToOverwriteExistingDestination() {
        val root = createTempDir(prefix = "metafiles-overwrite-")
        try {
            val source = File(root, "file.txt").apply { writeText("source") }
            val destination = File(root, "dest").apply { mkdir() }
            File(destination, "file.txt").writeText("keep")

            assertThrows(IllegalArgumentException::class.java) {
                StorageTransferEngine.copy(source, destination)
            }
            assertEquals("keep", File(destination, "file.txt").readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun moveDeletesSourceOnlyAfterVerifiedCopy() {
        val root = createTempDir(prefix = "metafiles-move-")
        try {
            val source = File(root, "move.txt").apply { writeText("move me") }
            val destination = File(root, "dest").apply { mkdir() }

            val result = StorageTransferEngine.move(source, destination)

            assertTrue(result.moved)
            assertFalse(source.exists())
            assertEquals("move me", result.destination.readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun refusesCopyIntoItself() {
        val root = createTempDir(prefix = "metafiles-self-")
        try {
            val source = File(root, "source").apply { mkdir() }
            val destination = File(source, "child").apply { mkdir() }
            assertThrows(IllegalArgumentException::class.java) {
                StorageTransferEngine.copy(source, destination)
            }
        } finally { root.deleteRecursively() }
    }
}
