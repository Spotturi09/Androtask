package com.androtask.app

import com.androtask.app.data.ResumeRepository
import com.androtask.app.data.RestoreMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ResumeRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun saveGetDeleteRoundTrip() {
        val repo = ResumeRepository(tmp.newFolder("r"))
        val r = SampleData.resume()
        repo.save(r)
        assertEquals(r, repo.get(r.id))
        assertEquals(1, repo.all().size)
        repo.delete(r.id)
        assertNull(repo.get(r.id))
    }

    @Test fun duplicateCreatesNewIdAndTitle() {
        val repo = ResumeRepository(tmp.newFolder("r"))
        val r = SampleData.resume(); repo.save(r)
        val copy = repo.duplicate(r.id)!!
        assertNotEquals(r.id, copy.id)
        assertEquals("Sample (copy)", copy.title)
        assertEquals(r.experience, copy.experience)
        assertEquals(2, repo.all().size)
    }

    @Test fun backupRestoresIntoEmptyStore() {
        val a = ResumeRepository(tmp.newFolder("a"))
        a.save(SampleData.resume()); a.save(SampleData.resume())
        val b = ResumeRepository(tmp.newFolder("b"))
        assertEquals(2, b.importBackup(a.exportBackup()))
        assertEquals(a.all().map { it.id }.toSet(), b.all().map { it.id }.toSet())
    }

    @Test fun restoreKeepsNewerWorkByDefault() {
        // QA BUG-01: back up, keep editing, restore -> the newer edits must survive.
        val repo = ResumeRepository(tmp.newFolder("r"))
        val r = SampleData.resume().copy(education = emptyList())
        repo.save(r)
        val backup = repo.exportBackup()
        repo.save(r.copy(education = SampleData.resume().education))

        val plan = repo.planRestore(backup)
        assertEquals(0, plan.newCount)
        assertEquals(listOf(r.id), plan.conflicts.map { it.id })

        val result = repo.restore(plan, RestoreMode.KEEP_BOTH)
        val all = repo.all()
        assertEquals(2, all.size)
        assertEquals(1, repo.get(r.id)!!.education.size) // newer version untouched
        val restored = result.restored.single()
        assertNotEquals(r.id, restored.id)
        assertEquals("Sample (restored)", restored.title)
        assertTrue(restored.education.isEmpty())
    }

    @Test fun restoreReplaceOverwritesAndReportsUnusedPhotos() {
        val dir = tmp.newFolder("r")
        val photo = File(dir.parentFile, "old.jpg").apply { writeText("x") }
        val repo = ResumeRepository(dir)
        val r = SampleData.resume()
        repo.save(r)
        val backup = repo.exportBackup()
        repo.save(r.copy(title = "Edited", personal = r.personal.copy(photoPath = photo.path)))

        val result = repo.restore(repo.planRestore(backup), RestoreMode.REPLACE)
        assertEquals(1, repo.all().size)
        assertEquals("Sample", repo.get(r.id)!!.title)
        assertEquals(listOf(photo.path), result.replacedPhotoPaths)
    }

    @Test fun restoreUsesBackupPhotoBytesAndDropsForeignPaths() {
        val a = ResumeRepository(tmp.newFolder("a"))
        val withPhoto = SampleData.resume().copy(personal = SampleData.resume().personal.copy(photoPath = "/other/device/p.jpg"))
        val noPhotoBytes = SampleData.resume().copy(personal = SampleData.resume().personal.copy(photoPath = "/other/device/q.jpg"))
        a.save(withPhoto); a.save(noPhotoBytes)
        val text = a.exportBackup(photos = mapOf(withPhoto.id to "AAAA"))

        val b = ResumeRepository(tmp.newFolder("b"))
        val plan = b.planRestore(text)
        assertEquals(mapOf(withPhoto.id to "AAAA"), plan.backup.photos)
        b.restore(plan, RestoreMode.KEEP_BOTH) { id -> if (plan.backup.photos[id] != null) "/new/$id.jpg" else null }
        assertEquals("/new/${withPhoto.id}.jpg", b.get(withPhoto.id)!!.personal.photoPath)
        assertNull(b.get(noPhotoBytes.id)!!.personal.photoPath) // path from another device is dropped
    }

    @Test fun version1BackupsStillLoad() {
        val repo = ResumeRepository(tmp.newFolder("r"))
        val v1 = """{"version":1,"resumes":[{"id":"abc","title":"Old"}]}"""
        assertEquals(1, repo.importBackup(v1))
        assertEquals("Old", repo.get("abc")!!.title)
    }

    @Test fun concurrentSavesOfSameResumeNeverCorruptIt() {
        val repo = ResumeRepository(tmp.newFolder("r"))
        val base = SampleData.resume()
        val threads = (1..8).map { n ->
            Thread { repeat(50) { i -> repo.save(base.copy(title = "t$n-$i")) } }
        }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        val all = repo.all()
        assertEquals(1, all.size)
        assertTrue(all.single().title.startsWith("t"))
        assertTrue(tmp.root.walk().none { it.name.endsWith(".tmp") })
    }

    @Test fun corruptFilesAreSkippedAndUnknownFieldsIgnored() {
        val dir = tmp.newFolder("r")
        File(dir, "bad.json").writeText("{not json")
        File(dir, "future.json").writeText("""{"id":"x","title":"From the future","newField":42}""")
        val all = ResumeRepository(dir).all()
        assertEquals(listOf("From the future"), all.map { it.title })
    }
}
