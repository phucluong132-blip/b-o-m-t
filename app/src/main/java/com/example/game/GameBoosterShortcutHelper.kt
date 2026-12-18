package com.example.game

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

object GameBoosterShortcutHelper {
    const val ACTION_LAUNCH_GAME_SHORTCUT = "com.example.game.ACTION_LAUNCH_GAME_SHORTCUT"
    const val EXTRA_SHORTCUT_GAME_PACKAGE = "extra_shortcut_game_package"

    fun isPinShortcutSupported(context: Context): Boolean {
        return runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }
            .getOrDefault(false)
    }

    fun pinGameBoosterShortcut(
        context: Context,
        packageName: String,
        appName: String
    ): Boolean {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty() || !isPinShortcutSupported(context)) return false
        val cleanName = appName.trim().ifBlank { cleanPkg }
        val iconCompat = resolveAppIconCompat(context, cleanPkg)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_LAUNCH_GAME_SHORTCUT
            putExtra(EXTRA_SHORTCUT_GAME_PACKAGE, cleanPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcut = ShortcutInfoCompat.Builder(
            context,
            "velo_boost_${cleanPkg.take(48)}"
        )
            .setShortLabel(cleanName)
            .setLongLabel("Boost $cleanName")
            .setIcon(iconCompat)
            .setIntent(launchIntent)
            .build()
        return runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
    }

    private fun resolveAppIconCompat(context: Context, packageName: String): IconCompat {
        val drawable = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull() ?: return IconCompat.createWithResource(context, R.mipmap.ic_launcher)

        return runCatching {
            val maxSize = 160
            val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: maxSize
            val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSize) ?: maxSize
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            IconCompat.createWithBitmap(bitmap)
        }.getOrElse {
            IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        }
    }
}
