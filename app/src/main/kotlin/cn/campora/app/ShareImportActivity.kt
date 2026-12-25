package cn.campora.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** Lightweight share target that forwards shared text/URLs (e.g., public articles or WeChat text)
 *  into [MainActivity] for manual import review. Never modifies launcher aliases or fetches secretly. */
class ShareImportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (shared.isNotEmpty()) {
                val forward = Intent(this, MainActivity::class.java).apply {
                    action = ACTION_IMPORT_NEWS
                    putExtra(EXTRA_SHARED_TEXT, shared.take(12_000))
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                startActivity(forward)
            }
        }
        finish()
    }

    companion object {
        const val ACTION_IMPORT_NEWS = "cn.campora.app.ACTION_IMPORT_NEWS"
        const val EXTRA_SHARED_TEXT = "shared_text"
    }
}
