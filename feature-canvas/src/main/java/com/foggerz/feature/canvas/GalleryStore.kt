package com.foggerz.feature.canvas

import java.io.File

/**
 * The GALLERY's canvases (InkFrame keeps up to four projects): each slot is
 * `<dir>/<id>.foggerz` plus `<id>.png` (thumbnail) and `<id>.meta`
 * (name | detail | modified). Pure file bookkeeping; the studio writes the
 * package through CanvasView so the format stays ProjectPackage.
 */
class GalleryStore(private val dir: File) {
    data class Entry(val id: String, val name: String, val detail: String, val modified: Long, val created: Long = modified) {
        fun file(dir: File) = File(dir, "$id.foggerz")
        fun thumb(dir: File) = File(dir, "$id.png")
    }

    val root: File get() = dir.apply { mkdirs() }

    fun list(): List<Entry> {
        val files = root.listFiles { f -> f.name.endsWith(".meta") } ?: return emptyList()
        return files.mapNotNull { f ->
            val parts = runCatching { f.readText() }.getOrNull()?.split("|") ?: return@mapNotNull null
            if (parts.size < 3) return@mapNotNull null
            val modified = parts[2].toLongOrNull() ?: 0L
            Entry(f.nameWithoutExtension, parts[0], parts[1], modified, parts.getOrNull(3)?.toLongOrNull() ?: modified)
        }.sortedWith(compareBy({ it.created }, { it.id }))
    }

    fun has(id: String): Boolean = File(root, "$id.meta").exists()

    fun write(id: String, name: String, detail: String, modified: Long = System.currentTimeMillis()) {
        val created = list().firstOrNull { it.id == id }?.created ?: modified
        File(root, "$id.meta").writeText("${name.replace("|", "/")}|${detail.replace("|", "/")}|$modified|$created")
    }

    fun projectFile(id: String) = File(root, "$id.foggerz")
    fun thumbFile(id: String) = File(root, "$id.png")

    fun delete(id: String) {
        for (ext in listOf("meta", "foggerz", "png")) File(root, "$id.$ext").delete()
    }

    val isFull: Boolean get() = list().size >= MAX

    companion object {
        const val MAX = 4
    }
}
