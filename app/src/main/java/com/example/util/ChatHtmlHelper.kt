package com.example.util

import com.example.data.model.ChatAttachment
import com.example.data.model.ChatLinkPreview
import com.example.data.model.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ChatHtmlHelper {

    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val youtubeRegex = Regex(
        """(?:youtube\.com/(?:watch\?v=|embed/|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})""",
        RegexOption.IGNORE_CASE
    )

    fun extractUrls(text: String): List<String> {
        return urlRegex.findAll(text)
            .map { it.value.trimEnd('.', ',', ')', ';', '!') }
            .distinct()
            .toList()
    }

    fun extractYoutubeVideoId(url: String): String? {
        return youtubeRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun formatIsoDate(date: Date = Date()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
    }

    fun formatDisplayTime(date: Date = Date()): String {
        return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(date)
    }

    fun parseMessagesHtml(html: String): List<ChatMessage> {
        if (html.isBlank()) return emptyList()
        val cleaned = removeBlocksByClass(html, "msg-date-separator")
        val bubbleBlocks = extractDivBlocksWithClass(cleaned, "msg-bubble")
        return bubbleBlocks.mapNotNull { block ->
            parseSingleBubble(block)
        }
    }

    private fun parseSingleBubble(blockHtml: String): ChatMessage? {
        // Extract data-date attribute on outer <div class="msg-bubble" data-date="...">
        val openTag = blockHtml.substringBefore(">", "")
        val dataDateAttr = Regex("""data-date\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(openTag)?.groupValues?.getOrNull(1)?.trim()

        // Extract <span class="msg-time">...</span>
        val timeText = Regex("""<span[^>]*class=["'][^"']*msg-time[^"']*["'][^>]*>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(blockHtml)?.groupValues?.getOrNull(1)?.let { stripHtmlTags(it).trim() } ?: ""

        val resolvedDate = dataDateAttr?.takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }
            ?: parseDateFromTimeText(timeText)
            ?: formatIsoDate()

        // Extract <div class="msg-text">...</div>
        val msgTextBlock = extractDivBlocksWithClass(blockHtml, "msg-text").firstOrNull()
        val innerMsgText = if (msgTextBlock != null) {
            unwrapOuterTag(msgTextBlock)
        } else {
            // Fallback: everything inside msg-bubble excluding msg-time
            unwrapOuterTag(blockHtml)
                .replace(Regex("""<span[^>]*class=["'][^"']*msg-time[^"']*["'][^>]*>.*?</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
        }

        // Extract link previews
        val previewBlocks = extractDivBlocksWithClass(innerMsgText, "msg-link-preview")
        val linkPreviews = previewBlocks.mapNotNull { parseLinkPreview(it) }

        // Remove link-preview blocks before parsing attachments & raw text
        val withoutPreviews = removeBlocksByClass(innerMsgText, "msg-link-preview")

        // Extract attachments (images & non-preview links)
        val attachments = mutableListOf<ChatAttachment>()
        var remainingHtml = withoutPreviews

        // 1. Anchor tags wrapping images or attachment files
        val anchorWithImgRegex = Regex(
            """<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>\s*<img\s+[^>]*src\s*=\s*["']([^"']+)["'][^>]*>\s*</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        remainingHtml = anchorWithImgRegex.replace(remainingHtml) { match ->
            val src = match.groupValues[2].trim()
            val fileName = src.substringAfterLast("/").ifBlank { "imagen" }
            attachments.add(ChatAttachment(href = src, name = fileName, isImage = true))
            ""
        }

        // 2. Standalone <img> tags (e.g., <img src="./chat_attachments/..." class="chat-img-preview">)
        val imgRegex = Regex("""<img\s+[^>]*src\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
        remainingHtml = imgRegex.replace(remainingHtml) { match ->
            val src = match.groupValues[1].trim()
            val fileName = src.substringAfterLast("/").ifBlank { "imagen" }
            attachments.add(ChatAttachment(href = src, name = fileName, isImage = true))
            ""
        }

        // 3. Attachment anchor tags (<a href="./chat_attachments/..." ...>...</a>)
        val attachmentAnchorRegex = Regex(
            """<a\s+[^>]*href\s*=\s*["']([^"']*chat_attachments/[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        remainingHtml = attachmentAnchorRegex.replace(remainingHtml) { match ->
            val href = match.groupValues[1].trim()
            val label = stripHtmlTags(match.groupValues[2]).replace("📎", "").trim()
                .ifBlank { href.substringAfterLast("/") }
            val isImg = label.endsWith(".png", true) || label.endsWith(".jpg", true) ||
                label.endsWith(".jpeg", true) || label.endsWith(".webp", true) || label.endsWith(".gif", true)
            attachments.add(ChatAttachment(href = href, name = label, isImage = isImg))
            ""
        }

        // Convert <br> tags to newlines and strip any other tags
        val plainText = remainingHtml
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .let { stripHtmlTags(it) }
            .let { unescapeHtml(it) }
            .trim()

        if (plainText.isBlank() && linkPreviews.isEmpty() && attachments.isEmpty()) {
            return null
        }

        return ChatMessage(
            dataDate = resolvedDate,
            timeText = timeText.ifBlank { formatDisplayTime() },
            text = plainText,
            linkPreviews = linkPreviews,
            attachments = attachments
        )
    }

    private fun parseLinkPreview(previewHtml: String): ChatLinkPreview? {
        val href = Regex("""<a\s+[^>]*href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(previewHtml)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it).trim() } ?: ""
        val imgSrc = Regex("""<img\s+[^>]*src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(previewHtml)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it).trim() } ?: ""

        // Title is typically in the first inner <div> inside msg-link-preview
        val inner = unwrapOuterTag(previewHtml)
        val titleDiv = Regex("""<div[^>]*>(.*?)</div>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(inner)?.groupValues?.getOrNull(1)
        val title = titleDiv?.let { unescapeHtml(stripHtmlTags(it)).trim() }
            ?: href.ifBlank { "Enlace" }

        val isYt = previewHtml.contains("yt-thumb-wrapper", ignoreCase = true) ||
            previewHtml.contains("yt-play-badge", ignoreCase = true) ||
            extractYoutubeVideoId(href) != null

        if (href.isBlank() && title.isBlank()) return null
        return ChatLinkPreview(
            title = title,
            url = href,
            imageUrl = imgSrc,
            isYoutube = isYt
        )
    }

    fun buildMessageBubbleHtml(msg: ChatMessage): String {
        val sb = StringBuilder()
        sb.append("""<div class="msg-bubble" data-date="${escapeHtmlAttr(msg.dataDate)}">""")
        sb.append("\n  <div class=\"msg-text\">\n    ")

        if (msg.text.isNotBlank()) {
            val escapedText = escapeHtmlText(msg.text).replace("\n", "<br>")
            sb.append(escapedText)
        }

        for (att in msg.attachments) {
            if (att.isImage) {
                sb.append("\n    <a href=\"${escapeHtmlAttr(att.href)}\" target=\"_blank\"><img src=\"${escapeHtmlAttr(att.href)}\" class=\"chat-img-preview\"></a>")
            } else {
                sb.append("\n    <br><a href=\"${escapeHtmlAttr(att.href)}\" target=\"_blank\">📎 ${escapeHtmlText(att.name)}</a>")
            }
        }

        for (preview in msg.linkPreviews) {
            sb.append("\n    <div class=\"msg-link-preview\">")
            sb.append("\n      <div style=\"font-size:0.85rem; font-weight:600; margin-bottom:4px; color:#e0e0e0;\">${escapeHtmlText(preview.title)}</div>")
            sb.append("\n      <a href=\"${escapeHtmlAttr(preview.url)}\" target=\"_blank\">")
            if (preview.isYoutube) {
                val thumb = preview.imageUrl.ifBlank {
                    extractYoutubeVideoId(preview.url)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" } ?: ""
                }
                sb.append("\n        <div class=\"yt-thumb-wrapper\">")
                if (thumb.isNotBlank()) {
                    sb.append("\n          <img src=\"${escapeHtmlAttr(thumb)}\" class=\"chat-img-preview\">")
                }
                sb.append("\n          <span class=\"yt-play-badge\"></span>")
                sb.append("\n        </div>")
            } else if (preview.imageUrl.isNotBlank()) {
                sb.append("\n        <img src=\"${escapeHtmlAttr(preview.imageUrl)}\" class=\"chat-img-preview\">")
            } else {
                sb.append("\n        <span>${escapeHtmlText(preview.url)}</span>")
            }
            sb.append("\n      </a>")
            sb.append("\n    </div>")
        }

        sb.append("\n  </div>")
        sb.append("\n  <span class=\"msg-time\">${escapeHtmlText(msg.timeText)}</span>")
        sb.append("\n</div>")
        return sb.toString()
    }

    fun serializeAllMessagesHtml(messages: List<ChatMessage>): String {
        // Explicitly exclude date separators as required by SPA design
        return messages.joinToString("\n") { buildMessageBubbleHtml(it) }
    }

    private fun parseDateFromTimeText(timeText: String): String? {
        val m = Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""").find(timeText) ?: return null
        val day = m.groupValues[1].padStart(2, '0')
        val month = m.groupValues[2].padStart(2, '0')
        val year = m.groupValues[3]
        return "$year-$month-$day"
    }

    private fun unwrapOuterTag(tagHtml: String): String {
        val firstClose = tagHtml.indexOf('>')
        val lastOpen = tagHtml.lastIndexOf("</")
        return if (firstClose != -1 && lastOpen > firstClose) {
            tagHtml.substring(firstClose + 1, lastOpen)
        } else {
            tagHtml
        }
    }

    private fun removeBlocksByClass(html: String, className: String): String {
        val blocks = extractDivBlocksWithClass(html, className)
        var result = html
        for (block in blocks) {
            result = result.replace(block, "")
        }
        return result
    }

    /**
     * Scans HTML for <div ... class="...className..."> and matches balanced <div>...</div> pairs
     * so nested divs (like .msg-text, .msg-link-preview, .yt-thumb-wrapper) are included completely.
     */
    private fun extractDivBlocksWithClass(html: String, className: String): List<String> {
        val results = mutableListOf<String>()
        val openStartRegex = Regex("""<div\b[^>]*class\s*=\s*["'][^"']*\b${Regex.escape(className)}\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
        val tagRegex = Regex("""<(/?)div\b[^>]*>""", RegexOption.IGNORE_CASE)

        var searchIndex = 0
        while (searchIndex < html.length) {
            val match = openStartRegex.find(html, searchIndex) ?: break
            val startIdx = match.range.first
            var depth = 0
            var endIdx = -1

            val tagIterator = tagRegex.findAll(html, startIdx).iterator()
            while (tagIterator.hasNext()) {
                val tag = tagIterator.next()
                val isClosing = tag.groupValues[1] == "/"
                if (isClosing) {
                    depth--
                    if (depth == 0) {
                        endIdx = tag.range.last + 1
                        break
                    }
                } else {
                    depth++
                }
            }

            if (endIdx > startIdx) {
                results.add(html.substring(startIdx, endIdx))
                searchIndex = endIdx
            } else {
                searchIndex = match.range.last + 1
            }
        }
        return results
    }

    fun stripHtmlTags(input: String): String {
        return input.replace(Regex("""<[^>]+>"""), "")
    }

    fun escapeHtmlText(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    fun escapeHtmlAttr(attr: String): String {
        return escapeHtmlText(attr)
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    fun unescapeHtml(html: String): String {
        return html
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
    }
}
