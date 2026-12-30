package com.tvshield.launcher.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppLoader {

    suspend fun loadLaunchableApps(context: Context): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val map = LinkedHashMap<String, AppInfo>()

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        queryActivitiesSafe(pm, leanbackIntent).forEach { info ->
            addAppIfValid(pm, info, selfPkg, isTvApp = true, target = map)
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        queryActivitiesSafe(pm, launcherIntent).forEach { info ->
            if (!map.containsKey(info.activityInfo?.packageName)) {
                addAppIfValid(pm, info, selfPkg, isTvApp = false, target = map)
            }
        }

        map.values.sortedWith(
            compareByDescending<AppInfo> { it.isTvApp }
                .thenBy { it.label.lowercase() }
        )
    }

    private fun queryActivitiesSafe(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())
    }

    private fun addAppIfValid(
        pm: PackageManager,
        info: ResolveInfo,
        selfPkg: String,
        isTvApp: Boolean,
        target: MutableMap<String, AppInfo>
    ) {
        val activityInfo = info.activityInfo ?: return
        val pkg = activityInfo.packageName ?: return
        if (pkg == selfPkg || pkg.isBlank()) return

        val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }
            .getOrNull()
            .takeUnless { it.isNullOrBlank() }
            ?: pkg

        val icon = runCatching { info.loadIcon(pm) }.getOrNull()
        target[pkg] = AppInfo(
            label = label,
            packageName = pkg,
            icon = icon,
            isTvApp = isTvApp
        )
    }

    fun getLaunchIntent(context: Context, packageName: String): Intent? {
        val pm = context.packageManager
        return runCatching {
            pm.getLeanbackLaunchIntentForPackage(packageName)
                ?: pm.getLaunchIntentForPackage(packageName)
        }.getOrNull()
    }
}
