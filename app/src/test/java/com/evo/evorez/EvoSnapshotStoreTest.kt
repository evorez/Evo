package com.evo.evorez

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EvoSnapshotStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newSessionDir(): File {
        val dir = tmp.newFolder("session")
        File(dir, "session.json").writeText(
            """{"version":2,"activeIndex":0,"tabs":[{"id":"a1"}],"groups":[]}"""
        )
        File(dir, "tab_a1.state").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(dir, "unrelated.txt").writeText("not-a-session-file")
        return dir
    }

    private fun save(
        session: File,
        root: File,
        id: String,
        label: String = "Label $id",
        createdAtMs: Long = 1_000L,
        tabCount: Int = 1
    ): EvoSnapshotStore.SnapshotMeta? {
        return EvoSnapshotStore.saveSnapshotSync(
            sessionDir = session,
            root = root,
            id = id,
            label = label,
            tabCount = tabCount,
            activeUrl = "https://example.com/",
            activeTitle = "Example",
            createdAtMs = createdAtMs
        )
    }

    @Test
    fun saveCopiesOnlySessionPayloadAndWritesMeta() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")

        val meta = save(session, root, "snap-1", "My label", tabCount = 3)

        assertNotNull(meta)
        val snapDir = File(root, "snap-1")
        assertTrue(File(snapDir, "session.json").isFile)
        assertTrue(File(snapDir, "tab_a1.state").isFile)
        assertFalse(File(snapDir, "unrelated.txt").exists())

        val listed = EvoSnapshotStore.listSync(root)
        assertEquals(1, listed.size)
        assertEquals("My label", listed[0].label)
        assertEquals(3, listed[0].tabCount)
        assertEquals("snap-1", listed[0].id)
        assertEquals("https://example.com/", listed[0].activeUrl)
    }

    @Test
    fun saveFailsWithoutLiveSessionFile() {
        val emptySession = tmp.newFolder("empty-session")
        val root = tmp.newFolder("tm")
        assertNull(save(emptySession, root, "snap-x"))
        assertEquals(0, EvoSnapshotStore.listSync(root).size)
    }

    @Test
    fun saveEvictsOldestBeyondCap() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        val total = EvoSnapshotStore.MAX_SNAPSHOTS + 3
        for (i in 0 until total) {
            val id = String.format(java.util.Locale.US, "s%03d", i)
            val meta = save(session, root, id, createdAtMs = 1_000L + i)
            assertNotNull(meta)
        }
        val listed = EvoSnapshotStore.listSync(root)
        assertEquals(EvoSnapshotStore.MAX_SNAPSHOTS, listed.size)
        // Oldest three evicted, newest retained.
        assertFalse(File(root, "s000").exists())
        assertFalse(File(root, "s001").exists())
        assertFalse(File(root, "s002").exists())
        assertTrue(File(root, "s003").exists())
        assertTrue(File(root, String.format(java.util.Locale.US, "s%03d", total - 1)).exists())
        // Newest first ordering.
        assertEquals(String.format(java.util.Locale.US, "s%03d", total - 1), listed[0].id)
    }

    @Test
    fun renameUpdatesLabelOnly() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        save(session, root, "snap-r", "Before", createdAtMs = 5L)

        assertTrue(EvoSnapshotStore.renameSync(root, "snap-r", "  After rename  "))

        val listed = EvoSnapshotStore.listSync(root)
        assertEquals(1, listed.size)
        assertEquals("After rename", listed[0].label)
        assertEquals(5L, listed[0].createdAtMs)
        assertTrue(File(File(root, "snap-r"), "session.json").isFile)
    }

    @Test
    fun renameRejectsBlankLabelAndUnknownId() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        save(session, root, "snap-r2", "Original")

        assertFalse(EvoSnapshotStore.renameSync(root, "snap-r2", "   "))
        assertFalse(EvoSnapshotStore.renameSync(root, "missing-id", "Label"))
        assertFalse(EvoSnapshotStore.renameSync(root, "../escape", "Label"))
        // Original label intact after rejected renames; valid rename works.
        assertEquals("Original", EvoSnapshotStore.listSync(root)[0].label)
        assertTrue(EvoSnapshotStore.renameSync(root, "snap-r2", "Okay"))
        assertEquals("Okay", EvoSnapshotStore.listSync(root)[0].label)
    }

    @Test
    fun deleteRemovesSnapshotDirectory() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        save(session, root, "snap-d")

        assertTrue(EvoSnapshotStore.deleteSync(root, "snap-d"))
        assertFalse(File(root, "snap-d").exists())
        assertEquals(0, EvoSnapshotStore.listSync(root).size)
        // Deleting again (or an unknown id) is a harmless no-op.
        assertFalse(EvoSnapshotStore.deleteSync(root, "snap-d"))
        assertFalse(EvoSnapshotStore.deleteSync(root, "../../etc"))
    }

    @Test
    fun prepareRestoreSwapsSessionFilesAndLeavesForeignFiles() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        val original = File(session, "session.json").readText()
        save(session, root, "snap-restore", createdAtMs = 9L)

        // Mutate the live session after the snapshot was taken.
        File(session, "session.json").writeText("""{"version":2,"live":true}""")
        File(session, "tab_live.state").writeBytes(byteArrayOf(9, 9))
        assertTrue(EvoSnapshotStore.prepareRestoreSync(session, File(root, "snap-restore")))

        assertEquals(original, File(session, "session.json").readText())
        assertTrue(File(session, "tab_a1.state").isFile)
        assertFalse(File(session, "tab_live.state").exists())
        // Files outside the session payload are never touched.
        assertTrue(File(session, "unrelated.txt").isFile)
    }

    @Test
    fun prepareRestoreRejectsMissingOrEmptySnapshot() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        val before = File(session, "session.json").readText()

        assertFalse(EvoSnapshotStore.prepareRestoreSync(session, File(root, "nope")))
        val emptySnap = tmp.newFolder("empty-snap")
        assertFalse(EvoSnapshotStore.prepareRestoreSync(session, emptySnap))
        // Live session untouched on failure.
        assertEquals(before, File(session, "session.json").readText())
    }

    @Test
    fun unicodeLabelsSurviveMetaRoundTrip() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        val label = "सत्र · टैब 🌙"
        save(session, root, "snap-unicode", label = label, createdAtMs = 42L)

        val meta = EvoSnapshotStore.readMeta(File(root, "snap-unicode"))
        assertNotNull(meta)
        assertEquals(label, meta!!.label)
        assertEquals(42L, meta.createdAtMs)
    }

    @Test
    fun listSyncSortsNewestFirstAndIgnoresStrayDirs() {
        val session = newSessionDir()
        val root = tmp.newFolder("tm")
        save(session, root, "older", createdAtMs = 100L)
        save(session, root, "newer", createdAtMs = 200L)
        // Directory without meta.properties is ignored, not crashed on.
        File(root, "corrupt-dir").mkdirs()

        val listed = EvoSnapshotStore.listSync(root)
        assertEquals(2, listed.size)
        assertEquals("newer", listed[0].id)
        assertEquals("older", listed[1].id)
    }
}
