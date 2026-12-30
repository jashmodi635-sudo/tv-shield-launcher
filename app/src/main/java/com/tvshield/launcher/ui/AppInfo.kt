package com.tvshield.launcher.ui

import android.graphics.drawable.Drawable

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable?,
    val isTvApp: Boolean
)
