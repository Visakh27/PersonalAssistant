package com.personal.assistant.data.imap

import com.sun.mail.imap.IMAPFolder
import java.util.Properties
import javax.mail.BodyPart
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Session
import javax.mail.UIDFolder

data class FetchedEmail(
    val uid: Long,
    val sender: String,
    val subject: String,
    val bodySnippet: String,
    val timestamp: Long
)

class ImapEmailClient {

    fun fetchNewEmails(
        email: String,
        appPassword: String,
        lastUid: Long,
        maxMessages: Int = 25
    ): Pair<List<FetchedEmail>, Long> {
        if (email.isBlank() || appPassword.isBlank()) return emptyList<FetchedEmail>() to lastUid

        val props = Properties().apply {
            put("mail.store.protocol", "imaps")
            put("mail.imaps.host", "imap.gmail.com")
            put("mail.imaps.port", "993")
            put("mail.imaps.ssl.enable", "true")
            put("mail.imaps.connectiontimeout", "15000")
            put("mail.imaps.timeout", "15000")
        }

        val session = Session.getInstance(props)
        val store = session.getStore("imaps")
        val results = mutableListOf<FetchedEmail>()
        var highestUid = lastUid

        try {
            store.connect("imap.gmail.com", email, appPassword)
            val inbox = store.getFolder("INBOX") as IMAPFolder
            inbox.open(Folder.READ_ONLY)

            try {
                val messages: Array<Message> = if (lastUid > 0L) {
                    inbox.getMessagesByUID(lastUid + 1, UIDFolder.LASTUID)
                } else {
                    val count = inbox.messageCount
                    if (count == 0) emptyArray()
                    else {
                        val start = (count - maxMessages + 1).coerceAtLeast(1)
                        inbox.getMessages(start, count)
                    }
                }

                for (msg in messages.takeLast(maxMessages)) {
                    val uid = inbox.getUID(msg)
                    if (uid <= lastUid) continue
                    if (uid > highestUid) highestUid = uid

                    val isBulk = msg.getHeader("List-Unsubscribe")?.isNotEmpty() == true
                    if (isBulk) continue

                    val from = msg.from?.firstOrNull()?.toString() ?: "Unknown"
                    val subject = msg.subject ?: "(No Subject)"
                    val body = extractText(msg).take(1200)
                    val ts = msg.receivedDate?.time ?: msg.sentDate?.time ?: System.currentTimeMillis()

                    results.add(
                        FetchedEmail(
                            uid = uid,
                            sender = from,
                            subject = subject,
                            bodySnippet = body,
                            timestamp = ts
                        )
                    )
                }
            } finally {
                if (inbox.isOpen) inbox.close(false)
            }
        } finally {
            if (store.isConnected) store.close()
        }

        return results to highestUid
    }

    private fun extractText(part: javax.mail.Part): String {
        return when {
            part.isMimeType("text/plain") -> part.content?.toString().orEmpty()
            part.isMimeType("text/html") -> {
                val html = part.content?.toString().orEmpty()
                html.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
            }
            part.isMimeType("multipart/*") -> {
                val mp = part.content as? Multipart ?: return ""
                val sb = StringBuilder()
                for (i in 0 until mp.count) {
                    val bp: BodyPart = mp.getBodyPart(i)
                    val t = extractText(bp)
                    if (t.isNotBlank()) {
                        sb.append(t).append('\n')
                        if (bp.isMimeType("text/plain")) break
                    }
                }
                sb.toString().trim()
            }
            else -> ""
        }
    }
}
