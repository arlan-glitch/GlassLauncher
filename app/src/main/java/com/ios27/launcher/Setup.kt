package com.ios27.launcher

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast

/** True when this app is the phone's current home app. */
fun isDefaultHome(ctx: Context): Boolean {
    return try {
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = ctx.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
        ri?.activityInfo?.packageName == ctx.packageName
    } catch (e: Exception) {
        false
    }
}

/**
 * Official way to become the home app (Android 10+): the system shows its own "set as default" dialog,
 * which is far more reliable than the old "Just once / Always" chooser.
 */
fun requestDefaultHome(ctx: Context) {
    try {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = ctx.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    Toast.makeText(ctx, "Glass Launcher is already your home app", Toast.LENGTH_SHORT).show()
                    return
                }
                val act = ctx as? Activity
                if (act != null) {
                    act.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 9201)
                    return
                }
            }
        }
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e2: Exception) {
        }
    }
}
