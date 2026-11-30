package com.androtask.app.data

import com.androtask.app.model.Resume
import com.androtask.app.model.newId
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A backup file. Version 2 added [photos]: each resume's photo as base64 JPEG keyed by resume id,
 * so photos survive a move to a new phone. Version 1 files (no photos) still load.
 */
@Serializable
data class Backup(
    val version: Int = 2,
    val resumes: List<Resume>,
    val photos: Map<String, String> = emptyMap(),
)

/** How to treat backup resumes whose id already exists on this device. */
enum class RestoreMode {
    /** Keep the resume on the device and add the backup's version as a separate copy. */
    KEEP_BOTH,

    /** Overwrite the resume on the device with the backup's version. */
    REPLACE,
}

/** What a restore would do, so the user can confirm before anything changes. */
data class RestorePlan(val backup: Backup, val newCount: Int, val conflicts: List<Resume>)

/** Outcome of a restore: resumes written, and photo paths that are no longer used by them. */
data class RestoreResult(val restored: List<Resume>, val replacedPhotoPaths: List<String>)

/**
 * Stores each resume as a JSON file in [dir]. Writes go to a temp file first and are then
 * renamed, so a crash mid-write never corrupts an existing resume. All methods are
 * synchronised because autosave, "save on background" and create can overlap.
 */
class ResumeRepository(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    init {
        dir.mkdirs()
    }

    private fun fileFor(id: String) = File(dir, "$id.json")

    @Synchronized
    fun all(): List<Resume> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { f -> runCatching { json.decodeFromString<Resume>(f.readText()) }.getOrNull() }
        .sortedByDescending { it.updatedAt }

    @Synchronized
    fun get(id: String): Resume? = fileFor(id).takeIf { it.exists() }
        ?.let { runCatching { json.decodeFromString<Resume>(it.readText()) }.getOrNull() }

    @Synchronized
    fun save(resume: Resume) {
        val tmp = File.createTempFile(resume.id, ".tmp", dir)
        tmp.writeText(json.encodeToString(resume))
        if (!tmp.renameTo(fileFor(resume.id))) {
            fileFor(resume.id).writeText(tmp.readText())
            tmp.delete()
        }
    }

    @Synchronized
    fun delete(id: String) {
        fileFor(id).delete()
    }

    @Synchronized
    fun duplicate(id: String): Resume? {
        val original = get(id) ?: return null
        val copy = original.copy(
            id = newId(),
            title = "${original.title} (copy)",
            updatedAt = System.currentTimeMillis(),
        )
        save(copy)
        return copy
    }

    /** Serialises all resumes. [photos] maps resume id to base64 JPEG and is filled by the app. */
    @Synchronized
    fun exportBackup(photos: Map<String, String> = emptyMap()): String =
        json.encodeToString(Backup(resumes = all(), photos = photos))

    /** Reads a backup file without changing anything. Throws if it isn't a backup. */
    @Synchronized
    fun planRestore(text: String): RestorePlan {
        val backup = json.decodeFromString<Backup>(text)
        val existing = backup.resumes.mapNotNull { get(it.id) }
        return RestorePlan(backup, backup.resumes.size - existing.size, existing)
    }

    /**
     * Writes the backup's resumes. Resumes that don't exist here keep their ids. For ids that do,
     * [mode] decides: [RestoreMode.KEEP_BOTH] saves the backup copy under a new id with
     * "(restored)" added to its title; [RestoreMode.REPLACE] overwrites. [photoFor] stores a
     * backup photo for the given resume id and returns its new path (or null).
     */
    @Synchronized
    fun restore(plan: RestorePlan, mode: RestoreMode, photoFor: (resumeId: String) -> String? = { null }): RestoreResult {
        val conflictIds = plan.conflicts.map { it.id }.toSet()
        val replacedPhotos = mutableListOf<String>()
        val restored = plan.backup.resumes.map { r ->
            val conflict = r.id in conflictIds
            val target = if (conflict && mode == RestoreMode.KEEP_BOTH) {
                r.copy(id = newId(), title = "${r.title} (restored)")
            } else r
            if (conflict && mode == RestoreMode.REPLACE) {
                get(r.id)?.personal?.photoPath?.let { replacedPhotos += it }
            }
            // A photo path from another device is meaningless here: use the backup's photo bytes
            // when there are some, otherwise keep the path only if that file exists on this device.
            val photo = photoFor(r.id) ?: r.personal.photoPath?.takeIf { File(it).exists() }
            target.copy(personal = target.personal.copy(photoPath = photo)).also { save(it) }
        }
        val stillUsed = all().mapNotNull { it.personal.photoPath }.toSet()
        return RestoreResult(restored, replacedPhotos.filter { it !in stillUsed })
    }

    /** Imports a backup, keeping both copies of any resume that already exists. Returns the count. */
    @Synchronized
    fun importBackup(text: String): Int = restore(planRestore(text), RestoreMode.KEEP_BOTH).restored.size
}
