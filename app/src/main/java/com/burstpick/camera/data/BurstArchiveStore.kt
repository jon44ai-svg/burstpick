package com.burstpick.camera.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists the burst archive as a single JSON file in app-private storage.
 *
 * One file rather than a database: the archive holds at most
 * [BurstArchive.MAX_RECORDS] records of a few fields each, so a whole-file
 * rewrite is cheaper and simpler than a schema, and there is no query to optimise.
 *
 * Reads never throw. A corrupt or partially-written index must not stop the app
 * from taking photos, so a failure degrades to an empty history — which is
 * recoverable by capturing another burst, unlike a crash on launch.
 */
class BurstArchiveStore(private val file: File) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Existing records, newest first; empty when there is no usable index. */
    fun load(): List<BurstRecord> = runCatching {
        if (!file.isFile) return emptyList()
        val text = file.readText()
        if (text.isBlank()) return emptyList()
        json.decodeFromString(ListSerializer(BurstRecord.serializer()), text)
    }.getOrDefault(emptyList())

    /**
     * Adds a record and writes the result.
     *
     * @return the new archive, or the existing one when the write failed
     */
    fun add(record: BurstRecord): List<BurstRecord> {
        val updated = BurstArchive.add(load(), record)
        return if (write(updated)) updated else load()
    }

    fun remove(batchId: String): List<BurstRecord> {
        val updated = BurstArchive.remove(load(), batchId)
        write(updated)
        return updated
    }

    /**
     * Writes atomically via a temporary file and rename.
     *
     * A partial write would otherwise leave an unparseable index that discards the
     * whole history on next load, which is a worse outcome than no history at all.
     */
    private fun write(records: List<BurstRecord>): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(ListSerializer(BurstRecord.serializer()), records))
        if (file.exists() && !file.delete()) return false
        tmp.renameTo(file)
    }.getOrDefault(false)
}
