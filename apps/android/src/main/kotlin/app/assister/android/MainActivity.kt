package app.assister.android

import app.assister.settings.api.messageForUser
import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import app.assister.core.system.impl.AndroidDeadlineReminders
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.assister.core.ui.theme.AssisterFormFactor
import app.assister.core.auth.AccountStatus
import app.assister.core.ui.components.TransientNotice
import app.assister.core.ui.theme.AssisterTheme
import app.assister.root.api.RootLayout
import com.arkivanov.decompose.defaultComponentContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Точка входа: общий корень Decompose на контексте, привязанном к жизненному циклу Activity. */
class MainActivity : ComponentActivity() {
    private var attachedToProfile = false
    private var pendingDocumentRequest: Int? = null

    internal val hasPendingDocumentRequest: Boolean get() = pendingDocumentRequest != null

    // ActivityResultRegistry передаёт системный requestCode при запуске выбора документа.
    // Запоминаем только его, чтобы при смене профиля закрыть конкретный диалог,
    // не завершая другие приложения и задачи Android.
    @Deprecated("Deprecated in Android; used to cancel the launched document picker")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (intent.action == Intent.ACTION_CREATE_DOCUMENT) pendingDocumentRequest = requestCode
        try {
            super.startActivityForResult(intent, requestCode, options)
        } catch (error: Exception) {
            if (pendingDocumentRequest == requestCode) pendingDocumentRequest = null
            throw error
        }
    }

    @Deprecated("Deprecated in Android; preserves ActivityResultRegistry dispatch")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (pendingDocumentRequest == requestCode) pendingDocumentRequest = null
        super.onActivityResult(requestCode, resultCode, data)
    }

    internal fun cancelPendingDocumentRequest() {
        pendingDocumentRequest?.let { requestCode ->
            pendingDocumentRequest = null
            finishActivity(requestCode)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingDocumentRequest?.let { outState.putInt("assister.pending_document_request", it) }
        super.onSaveInstanceState(outState)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            restoreDeadlineReminders()
            requestExactReminders()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        (application as AssisterApplication).detachActivity(this)
    }

    override fun onResume() {
        super.onResume()
        if (attachedToProfile) restoreDeadlineReminders()
    }

    private fun restoreDeadlineReminders() {
        val app = application as AssisterApplication
        lifecycleScope.launch(app.graph.dispatchers.io) { AndroidDeadlineReminders.restore(applicationContext) }
    }

    private fun requestReminderPermissions() {
        val prefs = getSharedPreferences("deadline_permissions", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            if (!prefs.getBoolean("notifications_asked", false)) {
                prefs.edit().putBoolean("notifications_asked", true).apply()
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else requestExactReminders()
    }

    private fun requestExactReminders() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) return
        val prefs = getSharedPreferences("deadline_permissions", MODE_PRIVATE)
        if (prefs.getBoolean("exact_asked", false)) return
        prefs.edit().putBoolean("exact_asked", true).apply()
        AlertDialog.Builder(this)
            .setTitle("Точные напоминания")
            .setMessage("Разрешите точные напоминания в настройках Android, чтобы получать их вовремя. Иначе система может задерживать уведомления.")
            .setPositiveButton("Открыть настройки") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) }
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Сплеш Ritm из темы Theme.Ritm.Starting; закрывается на первом кадре приложения.
        installSplashScreen()
        // Тема только тёмная: панели прозрачные поверх фона приложения, значки светлые.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        pendingDocumentRequest = savedInstanceState?.takeIf { it.containsKey("assister.pending_document_request") }?.getInt("assister.pending_document_request")
        val app = application as AssisterApplication
        if (!app.attachActivity(this)) return
        attachedToProfile = true
        val graph = app.graph
        val profileScope = app.profileScope
        graph.filePicker.register(this)
        graph.speechRecognizer.register(this)
        val showWelcome = app.isLocalProfile && app.firstLaunch.shouldShowWelcome()
        // Пока приложение на экране, монитор закрывает недели на границе и проверяет её при каждом возврате.
        lifecycleScope.launch {
            app.profileReady.first { it }
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val task = profileScope.launch {
                    graph.weekBoundaryMonitor.run { error ->
                        Log.e(AssisterApplication.TAG, "Не удалось обработать границу недели. Проверка повторится.", error)
                    }
                }
                try { task.join() } finally { task.cancel() }
            }
        }
        lifecycleScope.launch {
            app.profileReady.first { it }
            val task = profileScope.launch {
                graph.boardDao.observeReminderCards().first { it.isNotEmpty() }
                withContext(Dispatchers.Main.immediate) {
                    if (!isFinishing && !isDestroyed) requestReminderPermissions()
                }
            }
            try { task.join() } finally { task.cancel() }
        }
        setContent {
            val systemHaptic = LocalHapticFeedback.current
            val completionSound = remember {
                SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                ).build().let { pool -> pool to pool.load(this@MainActivity, R.raw.task_completed, 1) }
            }
            DisposableEffect(completionSound) { onDispose { completionSound.first.release() } }
            val completionHaptic = remember(systemHaptic, completionSound) {
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        if (hapticFeedbackType != HapticFeedbackType.Confirm) {
                            systemHaptic.performHapticFeedback(hapticFeedbackType)
                            return
                        }
                        if (getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                            completionSound.first.play(completionSound.second, 0.65f, 0.65f, 1, 0, 1f)
                        }
                        if (Settings.System.getInt(contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
                        @Suppress("DEPRECATION")
                        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            getSystemService(VibratorManager::class.java).defaultVibrator
                        } else getSystemService(VIBRATOR_SERVICE) as Vibrator
                        if (vibrator.hasVibrator()) {
                            val amplitude = if (vibrator.hasAmplitudeControl()) 150 else VibrationEffect.DEFAULT_AMPLITUDE
                            vibrator.vibrate(VibrationEffect.createOneShot(35, amplitude))
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalHapticFeedback provides completionHaptic) {
            AssisterTheme(formFactor = AssisterFormFactor.Mobile) {
                Box(Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase)) {
                    var onboarding by remember { mutableStateOf(showWelcome) }
                    var busy by remember { mutableStateOf(false) }
                    var error by remember { mutableStateOf<String?>(null) }
                    val login by graph.accountController.status.collectAsState()
                    val profileReady by app.profileReady.collectAsState()
                    val scope = rememberCoroutineScope()
                    when {
                        onboarding -> AndroidWelcomeScreen(
                            onContinue = { zone ->
                                busy = true
                                error = null
                                scope.launch {
                                    // Выбранный пояс сохраняется до подготовки профиля: шаг пояса его не перезапишет.
                                    runCatching { withContext(graph.dispatchers.io) { graph.loadAccountTimeZone(zone) } }
                                        .onSuccess { app.firstLaunch.complete(); app.prepareProfile(); onboarding = false }
                                        .onFailure { error = "Не удалось сохранить профиль: ${it.message ?: "неизвестная ошибка"}" }
                                    busy = false
                                }
                            },
                            error = error,
                            onSignIn = graph.accountController::signIn,
                            onRegister = graph.accountController::register,
                            emailCode = graph.accountController.emailCode?.collectAsState()?.value,
                            onRequestCode = graph.accountController::requestEmailCode,
                            recovery = login as? app.assister.core.auth.AccountStatus.Recovery,
                            onRecover = graph.accountController::recover,
                            confirmationEmail = (login as? app.assister.core.auth.AccountStatus.CheckEmail)?.email,
                            signInError = (login as? AccountStatus.LocalError)?.messageForUser(),
                            busy = busy || login == AccountStatus.SigningIn,
                            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        )
                        // Доска показывается после закрытия пропущенных недель, как на desktop.
                        !profileReady -> Box(Modifier.fillMaxSize().background(AssisterTheme.colors.bgBase))
                        else -> {
                            val root = remember { graph.rootComponentFactory(defaultComponentContext(), RootLayout.Mobile) }
                            graph.rootUi.Content(root, Modifier.fillMaxSize().safeDrawingPadding())
                            val status by app.accountCoordinator.status.collectAsState()
                            if (status == AccountStatus.Deleted) {
                                TransientNotice("Аккаунт удалён")
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
