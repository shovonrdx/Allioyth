package com.allioyth.forward.engine

import org.json.JSONObject

/**
 * One silent / data-only push mirrored to the owner's private Push Bridge VPS
 * (see push-bridge/server.py). Android cannot read another app's FCM payload,
 * so the source app/server mirrors its data payload to the bridge and
 * Allioyth polls it from there and forwards it to Telegram as a card.
 */
data class BridgePush(
    val id: Long,
    val title: String = "",
    val body: String = "",
    val app: String = "",
    val priority: String = "normal",
    val url: String = "",
    val data: Map<String, String> = emptyMap(),
    val createdAt: Long = 0L
)

object PushBridgeParser {

    /** Base URL as pasted by the user; tolerates a trailing "/" or "/poll". */
    fun normalizeBaseUrl(raw: String): String {
        var base = raw.trim().trimEnd('/')
        if (base.endsWith("/poll")) base = base.dropLast(5).trimEnd('/')
        return base
    }

    /** Parses a GET /poll response body. Malformed input yields an empty list. */
    fun parsePollResponse(raw: String): List<BridgePush> {
        if (raw.isBlank()) return emptyList()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("pushes") ?: return emptyList()
        val out = mutableListOf<BridgePush>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            if (id <= 0L) continue
            val data = mutableMapOf<String, String>()
            obj.optJSONObject("data")?.let { dataObj ->
                val keys = dataObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = dataObj.opt(k)?.toString().orEmpty()
                    if (k.isNotBlank() && v.isNotBlank()) data[k] = v
                }
            }
            out += BridgePush(
                id = id,
                title = CardFormatter.stripBidi(obj.optString("title", "")),
                body = CardFormatter.stripBidi(obj.optString("body", "")),
                app = CardFormatter.stripBidi(obj.optString("app", "")),
                priority = obj.optString("priority", "normal").trim().lowercase().ifBlank { "normal" },
                url = obj.optString("url", "").trim(),
                data = data,
                createdAt = obj.optLong("created_at", 0L)
            )
        }
        return out.sortedBy { it.id }
    }

    fun cardHtml(push: BridgePush, telemetry: DeviceTelemetry): String {
        val appLabel = push.app.ifBlank { "Push" }
        val highBadge = if (push.priority == "high") "  <code>HIGH</code>" else ""
        val sb = StringBuilder()
        sb.append(CardFormatter.appHeader(appLabel, "PUSH")).append(highBadge).append('\n')

        val title = push.title.trim()
        val body = push.body.trim()
        if (title.isNotBlank()) {
            sb.append("👤 <b>").append(CardFormatter.esc(title)).append("</b>\n")
        }
        if (body.isNotBlank() && body != title) {
            sb.append("<blockquote>")
                .append(CardFormatter.tidyLinksHtml(body.take(2000)))
                .append("</blockquote>\n")
        }
        if (push.url.isNotBlank()) {
            val safeUrl = CardFormatter.esc(push.url).replace("\"", "%22")
            sb.append("\n🔗 <a href=\"").append(safeUrl).append("\">Open Link</a>")
        }
        if (push.data.isNotEmpty()) {
            sb.append("\n\n<blockquote>")
            sb.append(push.data.entries.take(8).joinToString("\n") { (k, v) ->
                "<code>${CardFormatter.esc(k.take(40))}</code>: ${CardFormatter.esc(v.take(120))}"
            })
            sb.append("</blockquote>")
        }
        sb.append("\n\n").append(CardFormatter.minimalFooter(telemetry))
        return sb.toString()
    }
}
