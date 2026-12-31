package dev.homelab.pelodash.system

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import dev.homelab.pelodash.ui.MainActivity

internal fun isHomeApp(context: Context) =
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

/**
 * Brings PeloDash to the front. Android keeps a home screen apart from ordinary apps, so while
 * PeloDash is the home screen it has to be opened as one or a second copy would start.
 */
internal fun dashboardIntent(context: Context): Intent =
    if (isHomeApp(context)) homeScreenIntent() else Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal fun homeScreenIntent(): Intent =
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal data class OtherHome(val label: String, val component: ComponentName)

/** The tablet's other home screens, such as Peloton's own, which have no icon in an app list. */
internal fun otherHomes(context: Context): List<OtherHome> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        // Android's own stand-in, shown only while the real home screen starts, has the lowest priority.
        .filter { it.priority >= 0 && it.activityInfo.packageName != context.packageName }
        .map { OtherHome(it.loadLabel(pm).toString(), ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
}
