package com.woody.autosolver

import android.app.*
import android.content.Context
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager

class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopCapture(); stopSelf(); return START_NOT_STICKY }
        if (intent?.action == ACTION_START) {
            createNotification()
            val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            @Suppress("DEPRECATION")
            val data: Intent? = intent.getParcelableExtra(EXTRA_DATA)
            if (data == null) { SolverState.status.value = "Missing screen-capture permission result."; stopSelf(); return START_NOT_STICKY }
            try {
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projection = manager.getMediaProjection(code, data)
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION") (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
                reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, android.graphics.PixelFormat.RGBA_8888, 2)
                virtualDisplay = projection?.createVirtualDisplay("WoodySolver", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null)
                reader?.setOnImageAvailableListener({ r ->
                    val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * image.width
                        val bitmap = Bitmap.createBitmap(image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888)
                        bitmap.copyPixelsFromBuffer(buffer)
                        // Keep capture pipeline alive; board recognition is game-layout-specific and is not guessed.
                        SolverState.status.value = "Captured ${image.width}×${image.height} screen. Board calibration/recognition needed."
                        bitmap.recycle()
                    } catch (e: Exception) { SolverState.status.value = "Capture error: ${e.message ?: "unknown"}" }
                    finally { image.close() }
                }, null)
                SolverState.status.value = "Screen capture running."
            } catch (e: Exception) {
                SolverState.status.value = "Could not start capture: ${e.message ?: "unknown error"}"
                stopCapture()
            }
        }
        return START_NOT_STICKY
    }

    private fun createNotification() {
        val channel = "woody_capture"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(channel, "Woody screen capture", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = Notification.Builder(this, channel).setContentTitle("Woody Block Auto Solver")
            .setContentText("Screen capture is active").setSmallIcon(android.R.drawable.ic_menu_camera).build()
        startForeground(42, notification)
    }
    private fun stopCapture() {
        reader?.close(); reader = null
        virtualDisplay?.release(); virtualDisplay = null
        projection?.stop(); projection = null
    }
    override fun onDestroy() { stopCapture(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.woody.autosolver.START_CAPTURE"
        const val ACTION_STOP = "com.woody.autosolver.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
    }
}
