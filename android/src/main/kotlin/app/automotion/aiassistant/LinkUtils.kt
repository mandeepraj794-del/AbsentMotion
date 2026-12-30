package app.automotion.aiassistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object AutoMotionLinks {
    const val BRAND_NAME = "AutoMotion"
    const val BRAND_CREDIT = "Powered by Auto Motion"
    const val YOUTUBE_URL = "https://youtube.com/@auto_motion_official?si=zk_yanfIzAtL2CGQ"
    const val TELEGRAM_GROUP_URL = "https://t.me/+6QBJTx7RWlQ4ZGI9"
    const val TELEGRAM_DIRECT_URL = "https://t.me/Mr_Mandeep"
    const val INSTAGRAM_URL = "https://www.instagram.com/ak.expert.offical?dmpr=MTF5dWczY2Q3ODl6Zg=="
    const val SUPPORT_EMAIL = "mandeepraj793@gmail.com"
}

fun openExternalUrlSafe(context: Context, rawUrl: String) {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) return
    val uri = Uri.parse(clean)
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        val chooser = Intent.createChooser(intent, "Open link").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }.onFailure {
            Toast.makeText(context, "Could not open link on this device.", Toast.LENGTH_SHORT).show()
        }
    }
}

fun openSupportEmailSafe(context: Context, subject: String = "${app.automotion.ui.home.AutoMotionUiSlots.liveBrand.appName.ifBlank { AutoMotionLinks.BRAND_NAME }} Support", body: String = "") {
    val targetEmail = app.automotion.ui.home.AutoMotionUiSlots.liveBrand.supportEmail.ifBlank { AutoMotionLinks.SUPPORT_EMAIL }
    val uri = Uri.parse(
        "mailto:$targetEmail?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}",
    )
    val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(targetEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(fallback, "Send email")) }.onFailure {
            Toast.makeText(context, "Email: $targetEmail", Toast.LENGTH_LONG).show()
        }
    }
}
