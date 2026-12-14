package com.suvo.prismrec.ui

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.suvo.prismrec.core.PrismQuickTileService
import com.suvo.prismrec.core.RecordingService

/**
 * Transparent zero-UI trampoline activity launched by PrismQuickTileService
 * to obtain MediaProjection consent and immediately start RecordingService.
 */
class QuickRecordActivity : ComponentActivity() {

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            try {
                val svc = Intent(this, RecordingService::class.java).apply {
                    action = RecordingService.ACTION_START
                    putExtra(RecordingService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(RecordingService.EXTRA_RESULT_DATA, Intent(result.data))
                }
                ContextCompat.startForegroundService(this, svc)
            } catch (t: Throwable) {
                Toast.makeText(this, "Start failed: ${t.message}", Toast.LENGTH_LONG).show()
            }
        }
        PrismQuickTileService.requestSync(this)
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (RecordingService.isRecordingActive()) {
            try {
                startService(Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
            } catch (_: Throwable) {
            }
            PrismQuickTileService.requestSync(this)
            finish()
            return
        }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (mpm == null) {
            Toast.makeText(this, "Screen capture unavailable", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        try {
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        } catch (t: Throwable) {
            Toast.makeText(this, "Cannot start capture: ${t.message}", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
