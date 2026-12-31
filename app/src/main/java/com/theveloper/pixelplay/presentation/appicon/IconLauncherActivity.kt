package com.theveloper.pixelplay.presentation.appicon

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.theveloper.pixelplay.MainActivity

/**
 * Target of every [AppIcon] launcher alias. Forwards the launcher intent (with extras such as
 * benchmark flags) to MainActivity and finishes without drawing anything, so MainActivity is
 * always the root of the app's task and disabling an alias never finishes the user's task.
 */
class IconLauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val forwarded = Intent(this, MainActivity::class.java).apply {
            action = intent?.action ?: Intent.ACTION_MAIN
            intent?.categories?.forEach(::addCategory)
            intent?.extras?.let(::putExtras)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(forwarded)
        finish()
    }
}
