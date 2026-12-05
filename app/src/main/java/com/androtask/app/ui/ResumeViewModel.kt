package com.androtask.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.androtask.app.ai.AiException
import com.androtask.app.ai.AiMode
import com.androtask.app.ai.AiSettings
import com.androtask.app.billing.CreditStore
import com.androtask.app.ai.ResumeAi
import com.androtask.app.data.ResumeRepository
import com.androtask.app.data.RestoreMode
import com.androtask.app.data.RestorePlan
import com.androtask.app.model.Resume
import com.androtask.app.pdf.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** "Jane_Doe_Resume.pdf"; falls back to the title without doubling "Resume" ("My_Resume.pdf"). */
fun pdfFileName(resume: Resume): String {
    val base = resume.personal.fullName.ifBlank { resume.title }
        .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(Regex("\\s+"), "_")
        .ifBlank { "Resume" }
    return if (Regex("(^|[_-])(resume|cv)$", RegexOption.IGNORE_CASE).containsMatchIn(base)) "$base.pdf" else "${base}_Resume.pdf"
}

@OptIn(FlowPreview::class)
class ResumeViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ResumeRepository(File(app.filesDir, "resumes"))
    val aiSettings = AiSettings(app)

    /** AI Pro credit packs (Google Play). Connects on first use so start-up doesn't pay for it. */
    private val store = lazy { CreditStore(app, aiSettings.credits) }
    val creditStore: CreditStore by store

    /** Opens the store early when AI Pro is in use, to finish any purchase that wasn't counted yet. */
    fun connectStoreIfPro() {
        if (aiSettings.mode == AiMode.PRO && aiSettings.proAvailable) creditStore.connect()
    }

    override fun onCleared() {
        if (store.isInitialized()) creditStore.close()
    }

    private val _resumes = MutableStateFlow<List<Resume>>(emptyList())
    val resumes: StateFlow<List<Resume>> = _resumes.asStateFlow()

    /** False until resumes have been read from disk, so Home can show "loading" rather than "empty". */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val photoDir = File(app.filesDir, "photos")

    private val pendingSaves = MutableSharedFlow<Resume>(extraBufferCapacity = 64)

    /** Ids edited since their last write to disk. */
    private val dirty: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    init {
        viewModelScope.launch {
            _resumes.value = withContext(Dispatchers.IO) { repo.all() }
            _loaded.value = true
            withContext(Dispatchers.IO) { deleteOrphanPhotos() }
        }
        // Autosave: persist the latest edit shortly after typing stops.
        viewModelScope.launch {
            pendingSaves.debounce(400).collect { r ->
                // Skip if the resume was deleted while the save was pending.
                if (_resumes.value.any { it.id == r.id }) withContext(Dispatchers.IO) { saveIfDirty(r.id) }
            }
        }
    }

    @Synchronized
    private fun saveIfDirty(id: String) {
        if (dirty.remove(id)) resume(id)?.let { repo.save(it) }
    }

    /**
     * Writes every unsaved edit right now. Called when the app goes to the background so
     * nothing typed in the last moments is lost if Android kills the process.
     */
    fun saveDirtyNow() {
        dirty.toList().forEach { saveIfDirty(it) }
    }

    private fun refresh() {
        viewModelScope.launch { _resumes.value = withContext(Dispatchers.IO) { repo.all() } }
    }

    fun resume(id: String): Resume? = _resumes.value.firstOrNull { it.id == id }

    fun create(title: String): String {
        val r = Resume(title = title.ifBlank { "My Resume" })
        _resumes.value = listOf(r) + _resumes.value
        viewModelScope.launch(Dispatchers.IO) { repo.save(r) }
        return r.id
    }

    fun update(resume: Resume) {
        // Nothing changed (e.g. rename dialog saved with the same name): keep "Edited" time as is.
        val current = resume(resume.id)
        if (current != null && current == resume.copy(updatedAt = current.updatedAt)) return
        val updated = resume.copy(updatedAt = System.currentTimeMillis())
        _resumes.value = _resumes.value.map { if (it.id == updated.id) updated else it }
        dirty += updated.id
        pendingSaves.tryEmit(updated)
    }

    /** Writes any pending edit immediately (e.g. before exporting). */
    suspend fun flush(id: String) {
        withContext(Dispatchers.IO) { saveIfDirty(id) }
    }

    /**
     * Deletes a resume and returns it so the caller can offer Undo via [undoDelete].
     * The photo file is kept for now; unused photos are cleaned up on a later launch.
     */
    fun delete(id: String): Resume? {
        val removed = resume(id) ?: return null
        dirty -= id
        _resumes.value = _resumes.value.filterNot { it.id == id }
        viewModelScope.launch(Dispatchers.IO) { repo.delete(id) }
        return removed
    }

    fun undoDelete(resume: Resume) {
        if (_resumes.value.any { it.id == resume.id }) return
        _resumes.value = (_resumes.value + resume).sortedByDescending { it.updatedAt }
        viewModelScope.launch(Dispatchers.IO) { repo.save(resume) }
    }

    /** Duplicates share photo files, so only delete one nobody references. */
    private fun deletePhotoIfUnused(path: String?) {
        if (path != null && _resumes.value.none { it.personal.photoPath == path }) File(path).delete()
    }

    fun duplicate(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { flush(id); repo.duplicate(id) }
            refresh()
        }
    }

    /** Removes photo files that no saved resume points to (left by older versions or crashes). */
    private fun deleteOrphanPhotos() {
        val used = (repo.all() + _resumes.value).mapNotNull { it.personal.photoPath }
            .map { File(it).canonicalPath }.toSet()
        // Leave recent files alone: a photo picked moments ago may not be saved to disk yet.
        val cutoff = System.currentTimeMillis() - 10 * 60_000
        photoDir.listFiles().orEmpty()
            .filter { it.canonicalPath !in used && it.lastModified() < cutoff }
            .forEach { it.delete() }
    }

    suspend fun exportBackup(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            _resumes.value.forEach { repo.save(it) }
            // Embed each photo so it survives a move to a new phone.
            val photos = _resumes.value.mapNotNull { r ->
                val f = r.personal.photoPath?.let(::File)?.takeIf { it.isFile } ?: return@mapNotNull null
                r.id to android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
            }.toMap()
            val text = repo.exportBackup(photos)
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
            _resumes.value.size
        }
    }

    /** Reads a backup and reports what restoring it would do, without changing anything. */
    suspend fun planRestore(uri: Uri): Result<RestorePlan> = withContext(Dispatchers.IO) {
        runCatching {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            saveDirtyNow()
            repo.planRestore(text)
        }
    }

    suspend fun restore(plan: RestorePlan, mode: RestoreMode): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            saveDirtyNow()
            val result = repo.restore(plan, mode) photoFor@{ resumeId ->
                val b64 = plan.backup.photos[resumeId] ?: return@photoFor null
                val out = File(photoDir, "${resumeId}_${System.nanoTime()}.jpg").apply { parentFile?.mkdirs() }
                out.writeBytes(android.util.Base64.decode(b64, android.util.Base64.DEFAULT))
                out.absolutePath
            }
            result.replacedPhotoPaths.forEach { File(it).delete() }
            _resumes.value = repo.all()
            result.restored.size
        }
    }

    /**
     * Reads a picked image for the crop screen: upright (camera EXIF rotation applied on
     * Android 9+), at most 2048 px, and in a software bitmap so it can be cropped on a Canvas.
     */
    suspend fun decodeForCrop(uri: Uri): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val cr = getApplication<Application>().contentResolver
            val maxSide = 2048f
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(cr, uri)) { d, info, _ ->
                    val f = maxSide / max(info.size.width, info.size.height)
                    if (f < 1f) d.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
                    d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val bytes = cr.openInputStream(uri)!!.use { it.readBytes() }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: error("Unsupported image")
            }
        }
    }

    /** Saves an already cropped photo into app storage (downscaled) and attaches it to the resume. */
    suspend fun setPhoto(id: String, src: Bitmap): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val ctx = getApplication<Application>()
            val scale = 600f / max(src.width, src.height)
            val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
            // New file name each time so the UI and PDF never show a stale cached image.
            val out = File(ctx.filesDir, "photos/${id}_${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            val r = resume(id) ?: return@runCatching
            val old = r.personal.photoPath
            withContext(Dispatchers.Main) { update(r.copy(personal = r.personal.copy(photoPath = out.absolutePath))) }
            deletePhotoIfUnused(old)
        }
    }

    fun removePhoto(id: String) {
        val r = resume(id) ?: return
        update(r.copy(personal = r.personal.copy(photoPath = null)))
        viewModelScope.launch(Dispatchers.IO) { deletePhotoIfUnused(r.personal.photoPath) }
    }

    /** Builds the PDF in the cache directory. */
    suspend fun buildPdf(resume: Resume): File = withContext(Dispatchers.Default) {
        val file = File(getApplication<Application>().cacheDir, "exports/${pdfFileName(resume)}")
        PdfExporter.export(resume, file)
        file
    }

    suspend fun copyTo(file: File, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            Unit
        }
    }

    // ---- Gemini AI ----------------------------------------------------------------------

    private fun ai() = ResumeAi(aiSettings.backend())

    private fun <T> aiFailure(e: Throwable): Result<T> =
        Result.failure(if (e is AiException) e else AiException("Something went wrong: ${e.message}", AiException.Kind.BAD_RESPONSE, e))

    /** Reads an existing resume file with Gemini and saves it as a new resume. Returns its id. */
    suspend fun importWithAi(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cr = getApplication<Application>().contentResolver
            val mime = cr.getType(uri) ?: "application/octet-stream"
            val name = cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "Imported resume"
            val bytes = cr.openInputStream(uri)!!.use { it.readBytes() }
            val resume = ai().importResume(bytes, mime, name)
            repo.save(resume)
            withContext(Dispatchers.Main) { _resumes.value = listOf(resume) + _resumes.value }
            Result.success(resume.id)
        } catch (e: Exception) { aiFailure(e) }
    }

    /** "What changed" notes for resumes just produced by AI, shown once by the editor. */
    private val _aiNotes = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val aiNotes: StateFlow<Map<String, List<String>>> = _aiNotes.asStateFlow()
    fun consumeNotes(id: String) { _aiNotes.value = _aiNotes.value - id }

    /** Runs an AI rewrite that produces a new copy, saves it and returns its id. */
    private suspend fun aiCopy(id: String, op: (ResumeAi, Resume) -> com.androtask.app.ai.AiResult): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                flush(id)
                val original = resume(id) ?: error("Resume not found")
                val result = op(ai(), original)
                repo.save(result.resume)
                withContext(Dispatchers.Main) {
                    _resumes.value = listOf(result.resume) + _resumes.value
                    _aiNotes.value = _aiNotes.value + (result.resume.id to result.changes)
                }
                Result.success(result.resume.id)
            } catch (e: Exception) { aiFailure(e) }
        }

    suspend fun aiImprove(id: String) = aiCopy(id) { ai, r -> ai.improveResume(r) }
    suspend fun aiReformat(id: String, level: com.androtask.app.ai.CareerLevel) = aiCopy(id) { ai, r -> ai.reformatForLevel(r, level) }
    suspend fun aiTailor(id: String, jobText: String) = aiCopy(id) { ai, r -> ai.tailorToJob(r, jobText) }

    /** Turns shared/pasted job text into a description, downloading the page when it's just a link. */
    suspend fun resolveJobText(input: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = com.androtask.app.ai.JobPosting.firstUrl(input)
            Result.success(
                if (url != null && com.androtask.app.ai.JobPosting.isMostlyLink(input)) com.androtask.app.ai.JobPosting.fetch(url)
                else input.trim(),
            )
        } catch (e: Exception) { aiFailure(e) }
    }

    // ---- Shared job postings (Share → Resume Builder) ----
    private val _sharedJob = MutableStateFlow<String?>(null)
    val sharedJob: StateFlow<String?> = _sharedJob.asStateFlow()
    fun onJobShared(text: String) { if (text.isNotBlank()) _sharedJob.value = text }
    fun clearSharedJob() { _sharedJob.value = null }

    suspend fun aiSummary(id: String): Result<String> = withContext(Dispatchers.IO) {
        try { Result.success(ai().improveSummary(resume(id) ?: error("Resume not found"))) } catch (e: Exception) { aiFailure(e) }
    }

    suspend fun aiBullets(id: String, experienceId: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val r = resume(id) ?: error("Resume not found")
            val job = r.experience.first { it.id == experienceId }
            Result.success(ai().improveBullets(job, r.personal.jobTitle))
        } catch (e: Exception) { aiFailure(e) }
    }
}
