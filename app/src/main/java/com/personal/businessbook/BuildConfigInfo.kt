package com.personal.businessbook

import android.content.Context

/** Reads the installed version name without enabling BuildConfig generation. */
object BuildConfigInfo {
    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
