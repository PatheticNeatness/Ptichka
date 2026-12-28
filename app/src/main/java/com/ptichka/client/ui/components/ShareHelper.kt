package com.ptichka.client.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.ptichka.client.model.Tweet

object ShareHelper {

    fun copyToClipboard(context: Context, text: String, label: String = "Ptichka link") {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun shareText(context: Context, text: String, title: String = "Share post") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun fxTwitterUrl(tweet: Tweet): String {
        val cleanHandle = tweet.author.handle.removePrefix("@").ifBlank { "i" }
        return "https://fxtwitter.com/$cleanHandle/status/${tweet.id}"
    }
}
