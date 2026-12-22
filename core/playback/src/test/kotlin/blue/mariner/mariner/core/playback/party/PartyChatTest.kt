package blue.mariner.mariner.core.playback.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyChatTest {
    private fun message(id: Long, kind: PartyChatKind = PartyChatKind.Text, body: String = "m$id") =
        PartyChatMessage(
            id = id,
            kind = kind,
            userId = "u$id",
            displayName = "User $id",
            body = body
        )

    @Test
    fun `chat policy normalizes text strips unsafe controls and enforces scalar cap`() {
        assertEquals("hello", PartyChatPolicy.normalizedText("  hello \n"))
        assertNull(PartyChatPolicy.normalizedText(" \n\t "))
        assertNull(PartyChatPolicy.normalizedText("\u0007\u202E"))
        assertEquals("ab", PartyChatPolicy.normalizedText("a\u0007\u202Eb"))
        assertEquals("\uD83D\uDE00", PartyChatPolicy.normalizedText(" \uD83D\uDE00 "))

        val max = "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH)
        assertEquals(max, PartyChatPolicy.normalizedText(max))
        assertNull(PartyChatPolicy.normalizedText("a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH + 1)))
        val emojiMax = "\uD83D\uDE00".repeat(PartyChatPolicy.MAX_TEXT_LENGTH)
        assertEquals(emojiMax, PartyChatPolicy.normalizedText(emojiMax))
        assertNull(
            PartyChatPolicy.normalizedText(
                "\uD83D\uDE00".repeat(PartyChatPolicy.MAX_TEXT_LENGTH + 1)
            )
        )
    }

    @Test
    fun `clamped draft keeps complete grapheme clusters within scalar cap`() {
        val short = "short"
        assertEquals(short, PartyChatPolicy.clampedDraft(short))
        val max = "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH)
        assertEquals(max, PartyChatPolicy.clampedDraft(max))

        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val withFamily = "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH - 1) + family
        val clamped = PartyChatPolicy.clampedDraft(withFamily)
        assertEquals("a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH - 1), clamped)

        val combining = "e\u0301"
        val withCombining = "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH) + combining
        assertEquals(
            "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH),
            PartyChatPolicy.clampedDraft(withCombining)
        )

        val dense = "a".repeat(PartyChatPolicy.MAX_TEXT_LENGTH + 10)
        assertEquals(PartyChatPolicy.MAX_TEXT_LENGTH, PartyChatPolicy.clampedDraft(dense).length)
    }

    @Test
    fun `reaction whitelist matches the server and rejects unknown emoji`() {
        assertEquals(10, PartyChatPolicy.REACTION_EMOJIS.size)
        assertTrue(PartyChatPolicy.isValidReaction("\uD83D\uDD25"))
        assertTrue(PartyChatPolicy.isValidReaction("\u2764\uFE0F"))
        assertFalse(PartyChatPolicy.isValidReaction("\uD83C\uDF55"))
        assertFalse(PartyChatPolicy.isValidReaction(""))
        assertEquals(
            PartyChatPolicy.REACTION_EMOJIS.toSet().size,
            PartyChatPolicy.REACTION_EMOJIS.size
        )
    }

    @Test
    fun `chat history dedupes keeps monotonic order and bounds ring depth`() {
        val existing = listOf(message(1), message(3))
        val appended = PartyChatHistory.append(existing, message(2))
        assertEquals(listOf(1L, 2L, 3L), appended.map { it.id })
        assertEquals(existing, PartyChatHistory.append(existing, message(1, body = "changed")))
        assertEquals(
            listOf(0L, 1L, 3L),
            PartyChatHistory.append(existing, message(0)).map {
                it.id
            }
        )
        assertEquals(
            listOf(3L, 4L),
            PartyChatHistory.append(listOf(message(3), message(2)), message(4), maxHistory = 2)
                .map { it.id }
        )
        assertTrue(PartyChatHistory.append(existing, message(5), maxHistory = 0).isEmpty())

        val bounded = (0L..54L).fold(emptyList<PartyChatMessage>()) { acc, id ->
            PartyChatHistory.append(acc, message(id))
        }
        assertEquals(50, bounded.size)
        assertEquals(5L, bounded.first().id)
        assertEquals(54L, bounded.last().id)
    }

    @Test
    fun `chat backfill merge keeps fresh ring plus newer local messages`() {
        val existing =
            listOf(message(1, body = "old1"), message(3, body = "old3"), message(5, body = "old5"))
        val fresh =
            listOf(
                message(1, body = "fresh1"),
                message(2, body = "fresh2"),
                message(4, body = "fresh4")
            )
        val merged = PartyChatHistory.mergeBackfill(existing, fresh)
        assertEquals(listOf(1L, 2L, 4L, 5L), merged.map { it.id })
        assertEquals("fresh1", merged.first { it.id == 1L }.body)
        assertEquals("old5", merged.first { it.id == 5L }.body)

        val bounded = PartyChatHistory.mergeBackfill(existing, fresh, maxHistory = 3)
        assertEquals(listOf(2L, 4L, 5L), bounded.map { it.id })

        val emptyFresh = PartyChatHistory.mergeBackfill(existing, emptyList())
        assertEquals(listOf(1L, 3L, 5L), emptyFresh.map { it.id })
        assertTrue(PartyChatHistory.mergeBackfill(existing, fresh, maxHistory = 0).isEmpty())
    }

    @Test
    fun `outbox preserves FIFO order applies pacing and cancels cleanly`() {
        val outbox = PartyChatOutbox()
        val first = outbox.enqueueText(" hello ") as PartyChatEnqueueResult.Accepted
        assertEquals(1L, first.message.id)
        assertEquals(PartyChatKind.Text, first.message.kind)
        assertEquals("hello", first.message.body)
        val second = outbox.enqueueReaction("\uD83D\uDD25") as PartyChatEnqueueResult.Accepted
        assertEquals(2L, second.message.id)
        assertEquals(
            PartyChatOutboxRejectReason.InvalidBody,
            (outbox.enqueueText("   ") as PartyChatEnqueueResult.Rejected).reason
        )
        assertEquals(
            PartyChatOutboxRejectReason.InvalidBody,
            (outbox.enqueueReaction("x") as PartyChatEnqueueResult.Rejected).reason
        )
        assertEquals(2, outbox.pendingCount)
        assertTrue(outbox.isSending)

        val firstSend = outbox.nextSend(0L) as PartyChatSendDecision.Send
        assertEquals(1L, firstSend.messageId)
        assertEquals(0L, firstSend.waitMillis)
        assertEquals(0, firstSend.attempt)
        assertEquals(
            PartyChatSendOutcome.Succeeded(1L),
            outbox.onSendSucceeded(1L, 1_000L)
        )
        val reactionWait = outbox.nextSend(1_000L) as PartyChatSendDecision.Send
        assertEquals(2L, reactionWait.messageId)
        assertEquals(1_050L, reactionWait.waitMillis)
        assertEquals(150L, (outbox.nextSend(1_900L) as PartyChatSendDecision.Send).waitMillis)
        assertEquals(0L, (outbox.nextSend(2_050L) as PartyChatSendDecision.Send).waitMillis)
        assertTrue(outbox.onSendSucceeded(2L, 2_050L) is PartyChatSendOutcome.Succeeded)
        assertEquals(
            0L,
            outbox.nextSend(2_050L).let {
                (it as? PartyChatSendDecision.Idle)?.let { 0L } ?: -1L
            }
        )

        val third = outbox.enqueueText("next") as PartyChatEnqueueResult.Accepted
        assertEquals(350L, (outbox.nextSend(2_050L) as PartyChatSendDecision.Send).waitMillis)
        val remaining = outbox.cancelAll()
        assertEquals(listOf(third.message), remaining)
        assertEquals(0, outbox.pendingCount)
        assertFalse(outbox.isSending)
        assertEquals(PartyChatSendDecision.Idle, outbox.nextSend(2_050L))
        val fresh = outbox.enqueueText("fresh") as PartyChatEnqueueResult.Accepted
        assertEquals(0L, (outbox.nextSend(2_050L) as PartyChatSendDecision.Send).waitMillis)
        assertNotNull(fresh.message)
        assertEquals(fresh.message, outbox.cancelAll().single())
    }

    @Test
    fun `outbox retries throttled send with same head and bounded retry count`() {
        val outbox = PartyChatOutbox(
            PartyChatOutboxConfiguration(maxRetries = 2, textSendGapMillis = 100L)
        )
        val first = outbox.enqueueText("retry me") as PartyChatEnqueueResult.Accepted
        val second = outbox.enqueueText("after") as PartyChatEnqueueResult.Accepted

        assertEquals(PartyChatSendOutcome.Ignored, outbox.onSendFailed(999L, true, 0L))
        assertEquals(PartyChatSendOutcome.Ignored, outbox.onSendSucceeded(999L, 0L))

        val retry1 = outbox.onSendFailed(first.message.id, throttled = true, nowMillis = 10L)
        assertEquals(
            PartyChatSendOutcome.RetryScheduled(first.message.id, 1, 100L),
            retry1
        )
        assertEquals(
            first.message.id,
            (outbox.nextSend(10L) as PartyChatSendDecision.Send).messageId
        )
        assertEquals(1, (outbox.nextSend(110L) as PartyChatSendDecision.Send).attempt)
        val retry2 = outbox.onSendFailed(first.message.id, throttled = true, nowMillis = 110L)
        assertEquals(
            PartyChatSendOutcome.RetryScheduled(first.message.id, 2, 100L),
            retry2
        )
        assertEquals(2, (outbox.nextSend(210L) as PartyChatSendDecision.Send).attempt)
        val exhausted = outbox.onSendFailed(first.message.id, throttled = true, nowMillis = 210L)
        assertEquals(
            PartyChatSendOutcome.Failed(
                first.message.id,
                retries = 2,
                reason = PartyChatFailureReason.ThrottledRetriesExhausted
            ),
            exhausted
        )
        assertEquals(1, outbox.pendingCount)
        val next = outbox.nextSend(210L) as PartyChatSendDecision.Send
        assertEquals(second.message.id, next.messageId)
        assertEquals(0, next.attempt)
    }

    @Test
    fun `outbox non-throttled failure drops head immediately and queue bound applies`() {
        val outbox = PartyChatOutbox(PartyChatOutboxConfiguration(maxPending = 2))
        val first = outbox.enqueueText("one") as PartyChatEnqueueResult.Accepted
        val second = outbox.enqueueText("two") as PartyChatEnqueueResult.Accepted
        assertEquals(
            PartyChatOutboxRejectReason.QueueFull,
            (outbox.enqueueText("three") as PartyChatEnqueueResult.Rejected).reason
        )
        assertEquals(
            PartyChatSendOutcome.Failed(
                first.message.id,
                retries = 0,
                reason = PartyChatFailureReason.NonRetryable
            ),
            outbox.onSendFailed(first.message.id, throttled = false, nowMillis = 50L)
        )
        val next = outbox.nextSend(50L) as PartyChatSendDecision.Send
        assertEquals(second.message.id, next.messageId)
        assertEquals(0L, next.waitMillis)
        outbox.cancelAll()
    }

    @Test
    fun `chat activity tracks unread toasts reactions expiry and backfill`() {
        val activity = PartyChatActivity(roomId = "p1")
        activity.absorbHistory(
            listOf(message(1), message(2, kind = PartyChatKind.Reaction, body = "\uD83D\uDD25"))
        )
        assertEquals(0, activity.unreadCount(listOf(message(1))))
        assertTrue(activity.toasts.isEmpty())

        val closedText = activity.receive(message(3), nowSeconds = 10.0)
        assertTrue(closedText.isNew)
        assertEquals(3L, closedText.toast?.id)
        assertNull(closedText.reaction)
        assertEquals(1, activity.unreadCount(listOf(message(1), message(2), message(3))))
        assertEquals(
            1,
            activity.unreadCount(
                listOf(
                    message(1),
                    message(2),
                    message(3),
                    message(4, kind = PartyChatKind.Reaction)
                )
            )
        )

        val duplicate = activity.receive(message(3, body = "dup"), nowSeconds = 11.0)
        assertFalse(duplicate.isNew)
        assertNull(duplicate.toast)
        assertEquals(1, activity.toasts.size)

        val reaction = activity.receive(
            message(4, kind = PartyChatKind.Reaction, body = "\uD83D\uDD25"),
            nowSeconds = 12.0
        )
        assertNotNull(reaction.reaction)
        assertNull(reaction.toast)
        assertEquals(1, activity.visibleReactions.size)
        assertEquals(1, activity.toasts.size)

        activity.setOpen(true, listOf(message(1), message(2), message(3)))
        assertTrue(activity.toasts.isEmpty())
        assertEquals(0, activity.unreadCount(listOf(message(1), message(3))))
        val openText = activity.receive(message(5), nowSeconds = 13.0)
        assertTrue(openText.isNew)
        assertNull(openText.toast)
        assertEquals(0, activity.unreadCount(listOf(message(5))))

        activity.setOpen(false, listOf(message(5)))
        val moreTexts = (6L..10L).map { id ->
            activity.receive(message(id), nowSeconds = 14.0).toast?.id
        }
        assertEquals(listOf(6L, 7L, 8L, 9L, 10L), moreTexts)
        assertEquals(listOf(7L, 8L, 9L, 10L), activity.toasts.map { it.id })
        assertTrue(activity.prune(14.8))
        assertTrue(activity.visibleReactions.isEmpty())
        assertFalse(activity.prune(18.999))
        assertTrue(activity.prune(19.0))
        assertTrue(activity.toasts.isEmpty())

        val reactionActivity = PartyChatActivity()
        val bursts = (1L..5L).map { id ->
            reactionActivity.receive(
                message(id, kind = PartyChatKind.Reaction, body = "\uD83D\uDD25"),
                nowSeconds = 0.0
            ).reaction?.id
        }
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), bursts)
        assertEquals(listOf(2L, 3L, 4L, 5L), reactionActivity.visibleReactions.map { it.id })
        assertFalse(reactionActivity.prune(2.799))
        assertTrue(reactionActivity.prune(2.8))
        assertTrue(reactionActivity.visibleReactions.isEmpty())
        assertFalse(reactionActivity.prune(10.0))

        val toastActivity = PartyChatActivity()
        toastActivity.receive(message(1), nowSeconds = 0.0)
        toastActivity.receive(message(2), nowSeconds = 1.0)
        assertEquals(2, toastActivity.toasts.size)
        toastActivity.dismissToast(1L)
        assertEquals(listOf(2L), toastActivity.toasts.map { it.id })
        assertEquals(1, toastActivity.toasts.size)
    }

    @Test
    fun `backfill is silent and open backfill marks messages read`() {
        val closed = PartyChatActivity()
        closed.absorbHistory(listOf(message(1)))
        closed.absorbBackfill(listOf(message(1), message(2), message(3)), isOpen = false)
        assertEquals(2, closed.unreadCount(listOf(message(1), message(2), message(3))))
        assertTrue(closed.toasts.isEmpty())

        val open = PartyChatActivity(isOpen = true)
        open.absorbHistory(listOf(message(1)))
        open.receive(message(2), nowSeconds = 0.0)
        open.setOpen(true, listOf(message(1), message(2)))
        open.absorbBackfill(listOf(message(1), message(2), message(3)), isOpen = true)
        assertEquals(0, open.unreadCount(listOf(message(1), message(2), message(3))))
        assertTrue(open.toasts.isEmpty())

        val setClosed = PartyChatActivity()
        setClosed.setOpen(false, listOf(message(1), message(2)))
        assertEquals(0, setClosed.unreadCount(listOf(message(1), message(2))))
    }
}
