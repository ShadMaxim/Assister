package app.assister.core.speech.impl

import app.assister.core.speech.*

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.resume

/** Activity регистрирует запрос разрешения при создании, поэтому экземпляр один на приложение. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidSpeechRecognizer(private val context: Context) : app.assister.core.speech.SpeechRecognizer {
    private var permissionRequest: ((Boolean) -> Unit)? = null
    private var requestLauncher: androidx.activity.result.ActivityResultLauncher<String>? = null

    fun register(activity: ComponentActivity) {
        requestLauncher = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionRequest?.invoke(granted)
            permissionRequest = null
        }
    }

    override suspend fun capabilities(locale: String): SpeechCapabilities {
        val localeSupported = locale.equals("ru-RU", ignoreCase = true) && SpeechRecognizer.isRecognitionAvailable(context)
        val microphone = microphonePermission()
        return SpeechCapabilities(
            localeSupported = localeSupported,
            available = localeSupported && microphone == SpeechPermission.Granted,
            onDeviceSupported = localeSupported && android.os.Build.VERSION.SDK_INT >= 31,
            modelStatus = SpeechModelStatus.SystemManaged,
            microphonePermission = microphone,
            speechPermission = if (localeSupported) SpeechPermission.Granted else SpeechPermission.Restricted,
        )
    }

    override suspend fun requestPermissions(): SpeechPermissions {
        if (microphonePermission() == SpeechPermission.Granted) return SpeechPermissions(SpeechPermission.Granted, SpeechPermission.Granted)
        val granted = suspendCancellableCoroutine { continuation ->
            val launcher = requestLauncher
            if (launcher == null) continuation.resume(false)
            else {
                permissionRequest = { continuation.resume(it) }
                launcher.launch(Manifest.permission.RECORD_AUDIO)
                continuation.invokeOnCancellation { permissionRequest = null }
            }
        }
        val permission = if (granted) SpeechPermission.Granted else SpeechPermission.Denied
        return SpeechPermissions(permission, permission)
    }

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode): SpeechSession =
        AndroidSpeechSession(context, scope, locale, mode, emptyList())

    override fun start(scope: CoroutineScope, locale: String, mode: SpeechMode, contextualStrings: List<String>): SpeechSession =
        AndroidSpeechSession(context, scope, locale, mode, contextualStrings)

    private fun microphonePermission(): SpeechPermission = when {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> SpeechPermission.Granted
        else -> SpeechPermission.Undetermined
    }
}

private class AndroidSpeechSession(
    context: Context,
    private val scope: CoroutineScope,
    private val locale: String,
    private val mode: SpeechMode,
    private val contextualStrings: List<String>,
) : SpeechSession {
    private val mutableState = MutableStateFlow<SpeechState>(SpeechState.Starting)
    override val state: StateFlow<SpeechState> = mutableState.asStateFlow()
    private val recognizer: SpeechRecognizer? = SpeechRecognizer.createSpeechRecognizer(context)
    private var finished = false

    init {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { mutableState.value = SpeechState.Listening }
            override fun onBeginningOfSpeech() { mutableState.value = SpeechState.Listening }
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { if (!finished) mutableState.value = SpeechState.Finishing }
            override fun onError(error: Int) { complete(SpeechState.Error(errorMessage(error))) }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                complete(if (text.isBlank()) SpeechState.Error("Речь не распознана") else SpeechState.Success(text))
            }
            override fun onPartialResults(results: Bundle?) {
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { mutableState.value = SpeechState.Partial(it) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, mode == SpeechMode.OnDevice)
            if (contextualStrings.isNotEmpty()) putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, ArrayList(contextualStrings))
        }
        recognizer?.startListening(intent) ?: complete(SpeechState.Error("Системное распознавание речи недоступно"))
        scope.coroutineContext[ kotlinx.coroutines.Job ]?.invokeOnCompletion { if (!finished) cancel() }
    }

    override fun stop() { if (!finished) { mutableState.value = SpeechState.Finishing; recognizer?.stopListening() } }
    override fun cancel() { complete(SpeechState.Cancelled) }

    private fun complete(value: SpeechState) {
        if (finished) return
        finished = true
        mutableState.value = value
        recognizer?.cancel()
        recognizer?.destroy()
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Не удалось получить аудио с микрофона"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет доступа к микрофону"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Сеть недоступна для распознавания"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание речи уже занято"
        SpeechRecognizer.ERROR_NO_MATCH -> "Речь не распознана"
        else -> "Ошибка распознавания речи (код $error)"
    }
}
