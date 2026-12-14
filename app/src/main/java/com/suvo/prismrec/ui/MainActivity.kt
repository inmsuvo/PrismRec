package com.suvo.prismrec.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.suvo.prismrec.core.ConfigStore
import com.suvo.prismrec.core.PrismAccessibilityService
import com.suvo.prismrec.core.RecorderConfig
import com.suvo.prismrec.core.RecordingService
import com.suvo.prismrec.core.TouchCaptureManager
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {

    private lateinit var configStore: ConfigStore
    private var configState by mutableStateOf(RecorderConfig())
    private var uiState by mutableStateOf(StudioUiState())
    private var activeTab by mutableIntStateOf(0)
    private var editingFile by mutableStateOf<File?>(null)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val statusListener = RecordingService.StatusListener { recording, paused, elapsedMs, zoom, _, lastError ->
        val stoppedNow = uiState.isRecording && !recording
        val errText = lastError ?: ""
        if (uiState.isRecording == recording &&
            uiState.isPaused == paused &&
            uiState.elapsedMs == elapsedMs &&
            kotlin.math.abs(uiState.currentZoom - zoom) < 0.01f &&
            uiState.lastError == errText &&
            !stoppedNow
        ) {
            return@StatusListener
        }
        uiState = uiState.copy(
            isRecording = recording,
            isPaused = paused,
            elapsedMs = elapsedMs,
            currentZoom = zoom,
            lastError = errText,
            recordings = if (stoppedNow) loadRecordings() else uiState.recordings
        )
    }

    private val shizukuPermListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        refreshEnvironmentState()
    }

    private val customPillLogoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            saveCustomPillLogo(uri)
        }
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val dataCopy = Intent(result.data)
            RecordingService.setLastDiagnostic("Step 0: Projection granted, starting service...")
            mainHandler.post {
                try {
                    val svc = Intent(this, RecordingService::class.java).apply {
                        action = RecordingService.ACTION_START
                        putExtra(RecordingService.EXTRA_RESULT_CODE, result.resultCode)
                        putExtra(RecordingService.EXTRA_RESULT_DATA, dataCopy)
                    }
                    ContextCompat.startForegroundService(this, svc)
                } catch (t: Throwable) {
                    val err = "startForegroundService failed: ${t.javaClass.simpleName}: ${t.message}"
                    RecordingService.setLastDiagnostic(err)
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                }
            }
        } else {
            RecordingService.setLastDiagnostic("Screen capture cancelled (code=${result.resultCode}, hasData=${result.data != null})")
        }
    }

    private val runtimePermsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        launchScreenCapturePrompt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configStore = ConfigStore(this)
        configState = configStore.load()

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermListener)
        } catch (_: Throwable) {
        }

        RecordingService.setStatusListener(statusListener)

        setContent {
            PrismTheme {
                BackHandler(enabled = editingFile != null) {
                    editingFile = null
                }

                AnimatedContent(
                    targetState = editingFile,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    },
                    label = "rootRoute"
                ) { clip ->
                    if (clip != null) {
                        VideoEditorScreen(
                            file = clip,
                            onBack = { editingFile = null },
                            onShare = { shareRecording(it) },
                            onExportCreated = { created ->
                                refreshEnvironmentState()
                                editingFile = created
                            }
                        )
                    } else {
                        Scaffold(
                            containerColor = PrismTokens.Bg,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = PrismTokens.Surface,
                                    contentColor = PrismTokens.TextPrimary
                                ) {
                                    NavigationBarItem(
                                        selected = activeTab == 0,
                                        onClick = { activeTab = 0 },
                                        icon = { Icon(Icons.Default.Videocam, contentDescription = "Studio") },
                                        label = {
                                            Text(
                                                text = "Studio",
                                                fontFamily = PrismFonts.Body
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = PrismTokens.Accent,
                                            selectedTextColor = PrismTokens.Accent,
                                            indicatorColor = PrismTokens.Accent.copy(alpha = 0.14f),
                                            unselectedIconColor = PrismTokens.TextSecondary,
                                            unselectedTextColor = PrismTokens.TextSecondary
                                        )
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == 1,
                                        onClick = { activeTab = 1 },
                                        icon = { Icon(Icons.Default.Tune, contentDescription = "Controls") },
                                        label = {
                                            Text(
                                                text = "Controls",
                                                fontFamily = PrismFonts.Body
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = PrismTokens.Accent,
                                            selectedTextColor = PrismTokens.Accent,
                                            indicatorColor = PrismTokens.Accent.copy(alpha = 0.14f),
                                            unselectedIconColor = PrismTokens.TextSecondary,
                                            unselectedTextColor = PrismTokens.TextSecondary
                                        )
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.padding(innerPadding)) {
                                AnimatedContent(
                                    targetState = activeTab,
                                    transitionSpec = {
                                        val dir = if (targetState > initialState) 1 else -1
                                        (slideInHorizontally(tween(240)) { dir * it / 5 } + fadeIn(tween(220))) togetherWith
                                            (slideOutHorizontally(tween(180)) { -dir * it / 5 } + fadeOut(tween(180)))
                                    },
                                    label = "mainTab"
                                ) { tab ->
                                    if (tab == 0) {
                                        HomeScreen(
                                            config = configState,
                                            state = uiState,
                                            onConfigChange = { updateConfig(it) },
                                            onStartOrStop = { handleStartOrStop() },
                                            onTogglePause = {
                                                startService(Intent(this@MainActivity, RecordingService::class.java).apply {
                                                    action = RecordingService.ACTION_TOGGLE_PAUSE
                                                })
                                            },
                                            onRequestShizuku = { requestShizukuPermission() },
                                            onOpenAccessibility = {
                                                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                            },
                                            onRequestOverlay = {
                                                if (!Settings.canDrawOverlays(this@MainActivity)) {
                                                    startActivity(
                                                        Intent(
                                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                            Uri.parse("package:$packageName")
                                                        )
                                                    )
                                                }
                                            },
                                            onOpenEditor = { editingFile = it },
                                            onDeleteFile = { deleteRecording(it) }
                                        )
                                    } else {
                                        SettingsScreen(
                                            config = configState,
                                            onConfigChange = { updateConfig(it) },
                                            onPickCustomPillLogo = {
                                                try {
                                                    customPillLogoLauncher.launch("image/*")
                                                } catch (_: Throwable) {
                                                    Toast.makeText(this@MainActivity, "Unable to open gallery", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        RecordingService.setStatusListener(statusListener)
        refreshEnvironmentState()
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermListener)
        } catch (_: Throwable) {
        }
        RecordingService.setStatusListener(null)
        super.onDestroy()
    }

    private fun updateConfig(updated: RecorderConfig) {
        configState = updated
        configStore.save(updated)
    }

    private fun saveCustomPillLogo(uri: Uri) {
        try {
            val raw = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            if (raw == null) {
                Toast.makeText(this, "Could not decode selected image", Toast.LENGTH_SHORT).show()
                return
            }
            val size = minOf(raw.width, raw.height)
            val xOff = (raw.width - size) / 2
            val yOff = (raw.height - size) / 2
            val square = Bitmap.createBitmap(raw, xOff, yOff, size, size)
            val scaled = Bitmap.createScaledBitmap(square, 192, 192, true)
            val outFile = File(filesDir, "custom_pill_logo.png")
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            if (square != raw) square.recycle()
            if (scaled != square) scaled.recycle()
            raw.recycle()

            val updated = configState.copy().apply {
                customPillIconPath = outFile.absolutePath
                pillIconStyle = RecorderConfig.PILL_ICON_CUSTOM
            }
            updateConfig(updated)
            Toast.makeText(this, "Custom pill logo saved", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "Failed to save logo: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshEnvironmentState() {
        uiState = uiState.copy(
            shizukuReady = TouchCaptureManager.isShizukuReady(),
            accessibilityReady = PrismAccessibilityService.isRunning(),
            overlayReady = Settings.canDrawOverlays(this),
            recordings = loadRecordings()
        )
    }

    private fun requestShizukuPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                Toast.makeText(this, "Start Shizuku app first, then tap again", Toast.LENGTH_SHORT).show()
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(1001)
            } else {
                refreshEnvironmentState()
            }
        } catch (_: Throwable) {
            Toast.makeText(this, "Shizuku service not active", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleStartOrStop() {
        if (RecordingService.isRecordingActive()) {
            startService(Intent(this, RecordingService::class.java).apply {
                action = RecordingService.ACTION_STOP
            })
            return
        }
        RecordingService.setLastDiagnostic("")
        val needed = mutableListOf<String>()
        if ((configState.recordMicAudio || configState.recordInternalAudio) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            runtimePermsLauncher.launch(needed.toTypedArray())
        } else {
            launchScreenCapturePrompt()
        }
    }

    private fun launchScreenCapturePrompt() {
        try {
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        } catch (t: Throwable) {
            val err = "ScreenCaptureIntent failed: ${t.javaClass.simpleName}: ${t.message}"
            RecordingService.setLastDiagnostic(err)
            Toast.makeText(this, err, Toast.LENGTH_LONG).show()
        }
    }

    private fun loadRecordings(): List<File> {
        val base = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        val dir = File(base, "PrismRec")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".mp4") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    private fun shareRecording(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share Clip"))
        } catch (_: Throwable) {
            Toast.makeText(this, "Unable to share clip", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deleteRecording(file: File) {
        val baseName = file.name.removeSuffix(".mp4")
        file.delete()
        File(file.parentFile, "$baseName.prismrec.json").delete()
        File(file.parentFile, "${baseName}_sys.wav").delete()
        File(file.parentFile, "${baseName}_mic.wav").delete()
        refreshEnvironmentState()
    }
}
