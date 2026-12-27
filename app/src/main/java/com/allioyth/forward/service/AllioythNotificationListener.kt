package com.allioyth.forward.service

import android.app.Notification
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.allioyth.forward.AllioythApp
import com.allioyth.forward.engine.CardFormatter
import com.allioyth.forward.engine.NotificationClassifier
import com.allioyth.forward.engine.NotificationMediaHint
import com.allioyth.forward.engine.PendingReplyAction

class AllioythNotificationListener : NotificationListenerService() {

    private data class ExtractedNotif(
        val title: String,
        val body: String,
        val mediaHint: NotificationMediaHint? = null,
        val hasMessagingStyle: Boolean = false
    )

    private fun appLabel(pkg: String): String = runCatching {
        val ai = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(ai).toString()
    }.getOrDefault(pkg)

    private fun extractReplyAction(n: Notification): PendingReplyAction? {
        val actions = n.actions ?: return null
        for (act in actions) {
            val pi = act.actionIntent ?: continue
            val ri = act.remoteInputs?.firstOrNull() ?: continue
            return PendingReplyAction(pi, ri)
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun extractBigPicture(n: Notification): Bitmap? = runCatching {
        val extras = n.extras ?: return null
        if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
        }
    }.getOrNull()

    private fun isBubbleNotification(n: Notification): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            if (n.bubbleMetadata != null) return true
            if ((n.flags and Notification.FLAG_BUBBLE) != 0) return true
        }
        return false
    }

    private fun extractNotif(n: Notification): ExtractedNotif {
        val extras = n.extras ?: return ExtractedNotif("", "")
        val convTitle = CardFormatter.stripBidi(
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty()
        )
        val rawTitle = CardFormatter.stripBidi(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        )
        val subText = CardFormatter.stripBidi(
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        )

        var msgSender = ""
        var msgText = ""
        var dataMime = ""
        var dataUri: Uri? = null
        var hasMessagingStyle = false
        runCatching {
            val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
            val lastMsg = style?.messages?.lastOrNull()
            if (lastMsg != null) {
                hasMessagingStyle = true
                msgSender = CardFormatter.stripBidi(lastMsg.person?.name?.toString().orEmpty())
                msgText = CardFormatter.stripBidi(lastMsg.text?.toString().orEmpty())
                dataMime = lastMsg.dataMimeType?.trim().orEmpty()
                dataUri = lastMsg.dataUri
            }
        }

        val bigPicture = extractBigPicture(n)
        if (dataMime.isBlank() && bigPicture != null) {
            dataMime = "image/jpeg"
        }

        val bigText = CardFormatter.stripBidi(extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty())
        val text = CardFormatter.stripBidi(extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
        val lastTextLine = runCatching {
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.mapNotNull { it?.toString()?.let(CardFormatter::stripBidi) }
                ?.lastOrNull { it.isNotBlank() }
                .orEmpty()
        }.getOrDefault("")
        val tickerRaw = CardFormatter.stripBidi(n.tickerText?.toString().orEmpty())
        val (lineSender, lineBody) = NotificationClassifier.parseSenderColonMessage(lastTextLine)
        val (tickerSender, tickerBody) = NotificationClassifier.parseSenderColonMessage(tickerRaw)

        val rawTitleUsable = rawTitle.isNotBlank() &&
            !CardFormatter.isGenericOrUnknownSender(rawTitle) &&
            !NotificationClassifier.isGenericChatHeadTitle(rawTitle)
        val convTitleUsable = convTitle.isNotBlank() &&
            !CardFormatter.isGenericOrUnknownSender(convTitle) &&
            !NotificationClassifier.isGenericChatHeadTitle(convTitle)

        val title = when {
            convTitleUsable && msgSender.isNotBlank() &&
                !convTitle.equals(msgSender, true) && !convTitle.contains(msgSender, true) ->
                "$convTitle: $msgSender"
            convTitleUsable -> convTitle
            rawTitleUsable -> rawTitle
            msgSender.isNotBlank() -> msgSender
            lineSender.isNotBlank() -> lineSender
            tickerSender.isNotBlank() -> tickerSender
            convTitle.isNotBlank() -> convTitle
            rawTitle.isNotBlank() -> rawTitle
            subText.isNotBlank() -> subText
            else -> ""
        }

        val effectiveLineBody = if (lineSender.isNotBlank() && !title.contains(lineSender, true)) lastTextLine else lineBody
        val effectiveTickerBody = if (tickerSender.isNotBlank() && !title.contains(tickerSender, true)) tickerRaw else tickerBody

        // Prefer MessagingStyle's exact latest message; fall back through non-summary EXTRA_BIG_TEXT,
        // EXTRA_TEXT_LINES, EXTRA_TEXT, and tickerText (covers Messenger Chat Heads / Bubbles).
        val rawBody = when {
            msgText.isNotBlank() -> msgText
            bigText.isNotBlank() && !NotificationClassifier.isSummaryBody(bigText) -> bigText
            effectiveLineBody.isNotBlank() && !NotificationClassifier.isSummaryBody(effectiveLineBody) -> effectiveLineBody
            text.isNotBlank() && !NotificationClassifier.isSummaryBody(text) -> text
            effectiveTickerBody.isNotBlank() && !NotificationClassifier.isSummaryBody(effectiveTickerBody) -> effectiveTickerBody
            bigText.isNotBlank() -> bigText
            text.isNotBlank() -> text
            dataMime.startsWith("image/", true) -> "📷 Photo"
            dataMime.startsWith("audio/", true) -> "🎤 Voice message"
            dataMime.contains("pdf", true) || dataMime.startsWith("application/", true) -> "📄 Document"
            else -> ""
        }
        val body = CardFormatter.stripBidi(rawBody)
        val hint = if (dataMime.isNotBlank() || dataUri != null || bigPicture != null) {
            NotificationMediaHint(dataMime, dataUri, bigPicture)
        } else null
        return ExtractedNotif(title, body, hint, hasMessagingStyle)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val n = sbn.notification ?: return
        val isChatHeadPkg = pkg.lowercase() in NotificationClassifier.CHAT_HEAD_PACKAGES
        val isBubble = isBubbleNotification(n)

        // Native Android group summary suppression (stops "5 new messages from 2 chats" cleanly).
        // For Messenger Bubbles/Chat Heads, allow group summary only if it carries a concrete non-summary message.
        val isGroupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (isGroupSummary && !isChatHeadPkg && !isBubble) return

        val extracted = extractNotif(n)
        if (extracted.body.isBlank() && extracted.title.isBlank()) return
        if (isGroupSummary && (extracted.body.isBlank() || NotificationClassifier.isSummaryBody(extracted.body))) return

        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 || sbn.isOngoing
        val replyAction = extractReplyAction(n)
        val allowOngoing = isOngoing && NotificationClassifier.shouldAllowOngoingNotification(
            pkg = pkg,
            title = extracted.title,
            body = extracted.body,
            isBubble = isBubble,
            hasMessagingStyle = extracted.hasMessagingStyle,
            hasReplyAction = replyAction != null
        )

        AllioythApp.instance.engine.handleNotification(
            pkg = pkg,
            appName = appLabel(pkg),
            title = extracted.title,
            body = extracted.body,
            isOngoing = isOngoing && !allowOngoing,
            replyAction = replyAction,
            mediaHint = extracted.mediaHint
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extracted = extractNotif(n)
        if (extracted.title.isNotBlank()) {
            AllioythApp.instance.engine.handleVoipEnded(pkg, appLabel(pkg), extracted.title)
        }
    }
}

