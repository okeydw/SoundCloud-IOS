package com.scd.android

import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test

class AudioTransferTest {
    @Test fun expiredAttemptCancelsTheBlockedRequest() = kotlinx.coroutines.runBlocking {
        var now = 0L
        var cancelled = false
        val transfer = AudioTransfer { now }
        val result = transfer.run<String> {
            now = 30_000L
            try { kotlinx.coroutines.awaitCancellation() }
            finally { cancelled = true }
        }
        assertNull(result)
        assertTrue(cancelled)
    }

    @Test fun backgroundDownloadLetsPlayerAcquireSourceFirst() = kotlinx.coroutines.runBlocking {
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val finish = kotlinx.coroutines.CompletableDeferred<Unit>()
        val player = PlaybackPriority.launch(this) {
            started.complete(Unit)
            finish.await()
        }
        started.await()
        val download = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            PlaybackPriority.yieldToPlayer()
        }
        assertFalse(download.isCompleted)
        finish.complete(Unit)
        player.join()
        download.await()
    }

    @Test fun slowTransferStallsOnlyOnceBytesStop() {
        var now = 0L
        var bytes = 0L
        val transfer = AudioTransfer { now }
        val read = { bytes }
        transfer.register(read)
        repeat(5) {
            bytes += 10
            now += 20_000
            assertFalse(transfer.stalled())
        }
        now += 30_000
        assertTrue(transfer.stalled())
    }

    @Test fun failedRequestsDoNotExtendTheDeadline() {
        var now = 0L
        val transfer = AudioTransfer { now }
        repeat(3) {
            val read = { 0L }
            transfer.register(read)
            now += 10_000
            transfer.finish(read, false)
        }
        assertTrue(transfer.stalled())
        transfer.advanced()
        assertFalse(transfer.stalled())
    }

    @Test fun stalledTrackYieldsToTheQueueAndRetriesOnce() {
        val queue = OfflineDownloadQueue()
        queue.add(Track(urn = "a"), "list")
        queue.add(Track(urn = "b"), "list")
        val stalled = queue.poll(0)!!
        assertTrue(queue.defer(stalled, 500))
        assertEquals("b", queue.poll(501)?.track?.urn)
        assertNull(queue.poll(30_499))
        assertEquals(1L, queue.waitMillis(30_499))
        queue.add(Track(urn = "c"), null)
        assertEquals("c", queue.poll(30_499)?.track?.urn)
        assertSame(stalled, queue.poll(30_500))
        assertFalse(queue.defer(stalled, 31_000))
        assertNull(queue.waitMillis(31_000))
    }

    @Test fun cancelledRetriesStayOutOfTheQueue() {
        val queue = OfflineDownloadQueue()
        queue.add(Track(urn = "a"), "likes")
        val item = queue.poll(0)!!
        assertTrue(queue.defer(item, 20))
        assertEquals(setOf("a"), queue.cancel("likes"))
        assertFalse(queue.hasList("likes"))
        assertNull(queue.poll(60_000))
    }
}
