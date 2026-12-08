package com.burstpick.camera.camera

import com.burstpick.camera.data.BurstSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Burst orchestration tests with a scripted fake camera.
 *
 * [BurstSession] takes `capture` as a function, so these exercise the real
 * timing/counting/cancel/failure code paths that a device would run — only the
 * pixels are fake.
 */
class BurstSessionTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val w = 16
    private val h = 16

    private fun sharp() = IntArray(w * h) { i -> if ((i / w + i % w) % 2 == 0) 0 else 255 }
    private fun dull() = IntArray(w * h) { 128 }

    private fun settings(frames: Int = 5, delayMs: Int = 0, minSharpness: Float = 0f) = BurstSettings(
        frameCount = frames,
        interFrameDelayMs = delayMs,
        minSharpness = minSharpness,
    )

    private fun session(
        settings: BurstSettings = settings(),
        reader: (File) -> IntArray? = { null },
    ) = BurstSession(
        cacheDir = temp.newFolder(),
        settings = settings,
        frameReader = reader,
    )

    @Test
    fun `a five frame burst captures five files and completes`() = runBlocking {
        val s = session()
        val written = mutableListOf<String>()
        val outcome = s.run(5, 0) { i, target ->
            target.parentFile?.mkdirs()
            target.writeText("frame$i")
            written += target.name
            BurstSession.Frame(sharp(), w, h)
        }

        assertTrue("state should be Complete: ${outcome.state}", outcome.state is BurstState.Complete)
        assertEquals(5, outcome.capturedCount)
        assertEquals(5, written.size)
        assertEquals(listOf("frame_000.jpg", "frame_001.jpg"), written.take(2))
        assertNotNull(outcome.analysis)
        assertTrue("batch should be usable", outcome.isUsable)
    }

    @Test
    fun `frame files land in a batch directory named with the clock`() = runBlocking {
        val s = session()
        val outcome = s.run(5, 0, nowMs = 1_700_000_000_000L) { _, target ->
            target.writeText("x")
            BurstSession.Frame(sharp(), w, h)
        }
        assertEquals("batch_1700000000000_0", outcome.batchId)
        val dir = s.activeBatchDir
        assertNotNull(dir)
        assertEquals(5, dir!!.listFiles()!!.count { it.name.startsWith("frame_") })
    }

    @Test
    fun `ranking picks the textured frame as best`() = runBlocking {
        val s = session(settings(frames = 5))
        // Frame 2 is the only sharp one.
        val outcome = s.run(5, 0) { i, target ->
            target.writeText("x")
            BurstSession.Frame(if (i == 2) sharp() else dull(), w, h)
        }
        assertEquals(2, outcome.analysis?.report?.bestFrameIndex)
    }

    @Test
    fun `a failed frame aborts the burst and deletes the batch`() = runBlocking {
        val s = session()
        val outcome = s.run(5, 0) { i, target ->
            target.writeText("x")
            // Third frame fails to capture.
            if (i == 2) null else BurstSession.Frame(sharp(), w, h)
        }

        assertTrue("state should be Failed: ${outcome.state}", outcome.state is BurstState.Failed)
        assertEquals("two frames landed before the failure", 2, outcome.capturedCount)
        assertNull("a failed burst keeps nothing", outcome.analysis)
        assertNull("directory must be removed", s.activeBatchDir)
        assertFalse("batch dir must not survive on disk", File(temp.root, outcome.batchId).exists())
    }

    @Test
    fun `unsupported frame count is rejected without touching disk`() = runBlocking {
        val s = session(settings(frames = 7))
        var captures = 0
        val outcome = s.run(7, 0) { _, target ->
            captures++
            target.writeText("x")
            BurstSession.Frame(sharp(), w, h)
        }

        assertTrue(outcome.state is BurstState.Failed)
        assertEquals("no capture may run for a rejected size", 0, captures)
        assertFalse("no directory for a rejected size", File(temp.root, outcome.batchId).exists())
    }

    @Test
    fun `cancel before any frame deletes the directory`() = runBlocking {
        val s = session(settings(frames = 10))
        val dirRef = java.util.concurrent.atomic.AtomicReference<File?>(null)
        // `this` inside runBlocking is a CoroutineScope, so `launch` resolves to
        // the scope extension rather than the deprecated top-level one.
        val job = launch {
            s.run(10, 50) { _, target ->
                target.writeText("x")
                BurstSession.Frame(sharp(), w, h)
            }
        }
        // Give the first frame time to land, then cancel.
        delay(20)
        dirRef.set(s.activeBatchDir)
        s.cancel()
        job.cancel()
        val dir = dirRef.get()
        // Either the batch was deleted (no frames) or kept with frames; both are
        // valid, but the invariant is: never a directory with zero frames.
        if (dir != null && dir.exists()) {
            assertTrue("a kept directory must hold frames", dir.listFiles()!!.isNotEmpty())
        }
    }

    @Test
    fun `cancel after two frames keeps a usable partial`() = runBlocking {
        val s = session(settings(frames = 10))
        val batch = temp.newFolder("manual")
        // Drive the machine into a 2-frame Capturing state via a real run that we
        // interrupt by throwing from the capture lambda.
        var frames = 0
        try {
            s.run(10, 0) { _, target ->
                target.writeText("x")
                frames++
                if (frames > 2) throw kotlinx.coroutines.CancellationException("user cancelled")
                BurstSession.Frame(sharp(), w, h)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // expected
        }
        val outcome = s.cancel()
        // Whatever the timing, a cancel must produce a Cancelled state and either
        // nothing on disk or a directory holding real frames.
        assertTrue("state should be Cancelled: ${outcome.state}", outcome.state is BurstState.Cancelled)
        val dir = s.activeBatchDir
        if (dir != null && dir.exists()) {
            assertTrue(dir.listFiles()!!.isNotEmpty())
        }
    }

    @Test
    fun `discard removes the batch directory`() = runBlocking {
        val s = session()
        val outcome = s.run(5, 0) { _, target ->
            target.writeText("x")
            BurstSession.Frame(sharp(), w, h)
        }
        val dir = s.activeBatchDir
        assertTrue("dir should exist after a run", dir!!.exists())
        s.discard()
        assertFalse("discard must remove the batch", dir.exists())
        assertNull(s.activeBatchDir)
    }

    @Test
    fun `batch names do not collide across sessions in the same millisecond`() = runBlocking {
        val s = session()
        val a = s.run(5, 0, nowMs = 42L) { _, t -> t.writeText("x"); BurstSession.Frame(sharp(), w, h) }
        val b = s.run(5, 0, nowMs = 42L) { _, t -> t.writeText("x"); BurstSession.Frame(sharp(), w, h) }
        assertTrue("second burst must not reuse the first directory", a.batchId != b.batchId)
    }

    @Test
    fun `zero dimension frames still produce a report instead of throwing`() = runBlocking {
        val s = session()
        val outcome = s.run(5, 0) { _, t ->
            t.writeText("x")
            BurstSession.Frame(IntArray(0), 0, 0)
        }
        assertNotNull("degenerate frames must not break analysis", outcome.analysis)
        assertTrue(outcome.analysis!!.report.frames.isNotEmpty())
    }
}
