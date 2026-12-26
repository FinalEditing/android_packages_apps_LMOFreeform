package com.libremobileos.freeform.receiver

import android.app.ActivityOptions
import android.app.WindowConfiguration
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.provider.Settings
import android.view.WindowManager
import com.libremobileos.freeform.LMOFreeformServiceManager
import com.libremobileos.freeform.utils.Debug
import com.libremobileos.freeform.utils.Logger
import kotlin.math.roundToInt

/**
 * @author KindBrave
 * @since 2023/9/19
 */
class StartFreeformReceiver : BroadcastReceiver() {
    private val logger = Logger(TAG)
    companion object {
        private const val TAG = "StartFreeformReceiver"
        private const val SIDEBAR_PACKAGE_NAME = "com.libremobileos.sidebar"
        private const val ACTION = "com.libremobileos.freeform.START_FREEFORM"
        private const val FREEFORM_LAUNCH_MODE = "freeform_launch_mode"
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION) {
            val isNativeFreeformEnabled = Settings.System.getInt(
                context.contentResolver,
                FREEFORM_LAUNCH_MODE,
                1
            ) == 0
            val isSideBarBroadcast =
                intent.getStringExtra("packageName").equals(SIDEBAR_PACKAGE_NAME)
            if (isNativeFreeformEnabled && !isSideBarBroadcast) {
                launchAppInNativeFreeform(context, intent)
            } else {
                launchAppInLMOFreeform(context, intent)
            }
        }
    }

    private fun launchAppInLMOFreeform(context: Context, intent: Intent) {
        if (Debug.isDebug) logger.d("onReceive ${intent.extras}")
        val packageName = intent.getStringExtra("packageName")
        val activityName = intent.getStringExtra("activityName")
        val userId = intent.getIntExtra("userId", 0)
        val taskId = intent.getIntExtra("taskId", -1)

        if (packageName != null && activityName != null) {
            val screenWidth = context.resources.displayMetrics.widthPixels
            val screenHeight = context.resources.displayMetrics.heightPixels
            val screenDensityDpi = context.resources.displayMetrics.densityDpi
            LMOFreeformServiceManager.createWindow(
                packageName,
                activityName,
                userId,
                taskId,
                (screenWidth * 0.7f).roundToInt(),
                (screenHeight * 0.4f).roundToInt(),
                screenDensityDpi,
            )
        }
    }

    private fun launchAppInNativeFreeform(context: Context, intent: Intent) {
        val packageName = intent.getStringExtra("packageName") ?: return
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val bounds = windowManager?.maximumWindowMetrics?.bounds ?: return

        val centerX = bounds.width() / 2
        val centerY = bounds.height() / 2
        val width = (bounds.width() * 0.5).roundToInt()
        val height = (bounds.height() * 0.5).roundToInt()
        val launchBounds = Rect(
            centerX - width / 2,
            centerY - height / 2,
            centerX + width / 2,
            centerY + height / 2
        )

        val activityOptions = ActivityOptions.makeBasic().apply {
            setLaunchWindowingMode(WindowConfiguration.WINDOWING_MODE_FREEFORM)
            setLaunchBounds(launchBounds)
            setTaskAlwaysOnTop(true)
        }

        val startAppIntent = context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            startAppIntent?.let {
                context.startActivity(it, activityOptions.toBundle())
            }
        } catch (e: Exception) {
            logger.e("Error launching app in native freeform: $e")
        }
    }
}
