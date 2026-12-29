package com.spatialdex.privilege

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object AppCatalog {
    fun listLauncherApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent =
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolves =
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .sortedBy { it.loadLabel(pm).toString().lowercase() }
        return resolves
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                LaunchableApp(
                    packageName = it.activityInfo.packageName,
                    activityName = it.activityInfo.name,
                    label = it.loadLabel(pm).toString(),
                    icon = it.loadIcon(pm),
                )
            }
    }
}
