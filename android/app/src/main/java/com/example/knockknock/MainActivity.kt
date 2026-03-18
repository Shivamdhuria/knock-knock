package com.example.knockknock

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.knockknock.audio.FeatureExtractor
import com.example.knockknock.audio.KnockDetector
import com.example.knockknock.audio.KnockEvent
import com.example.knockknock.ml.KnockClassifier
import com.example.knockknock.ui.LockScreen
import com.example.knockknock.ui.LockScreenState
import com.example.knockknock.ui.SettingsScreen
import com.example.knockknock.ui.theme.KnockKnockTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KnockKnockTheme {
                SecretKnockApp()
            }
        }
    }
}

private const val PREFS_NAME = "knock_prefs"
private const val KEY_THRESHOLD = "threshold"

@Composable
private fun SecretKnockApp() {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Log.d(TAG, "RECORD_AUDIO permission granted=$granted")
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            Log.d(TAG, "Requesting RECORD_AUDIO permission")
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    var showSettings by remember { mutableStateOf(false) }

    if (showSettings) {
        val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
        val savedThreshold = remember { prefs.getFloat(KEY_THRESHOLD, 0.85f) }

        SettingsScreen(
            currentThreshold = savedThreshold,
            onThresholdChanged = { newValue ->
                prefs.edit().putFloat(KEY_THRESHOLD, newValue).apply()
            },
            onBack = { showSettings = false }
        )
    } else if (hasPermission) {
        KnockListeningScreen(
            onLongPress = { showSettings = true }
        )
    } else {
        LockScreen(
            state = LockScreenState.LISTENING,
            isListening = false,
            failureAttempts = 0,
            lockoutRemainingSeconds = 0,
            knockCount = 0,
            lastKnockAmplitude = 0f,
            onToggleListening = {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onLongPress = {}
        )
    }
}

@Suppress("MissingPermission")
@Composable
private fun KnockListeningScreen(onLongPress: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    val classifier = remember {
        KnockClassifier(context).apply {
            threshold = prefs.getFloat(KEY_THRESHOLD, 0.85f)
        }
    }

    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val detector = remember { KnockDetector(scope) }

    var screenState by remember { mutableStateOf(LockScreenState.LISTENING) }
    var isListening by remember { mutableStateOf(false) }
    var failureAttempts by remember { mutableIntStateOf(0) }
    var lockoutSeconds by remember { mutableIntStateOf(0) }
    var knockCount by remember { mutableIntStateOf(0) }
    var lastKnockAmplitude by remember { mutableStateOf(0f) }

    // Reload threshold when returning from settings
    LaunchedEffect(Unit) {
        classifier.threshold = prefs.getFloat(KEY_THRESHOLD, 0.85f)
        Log.d(TAG, "Threshold loaded: ${classifier.threshold}")
    }

    // Collect knock events (always collecting, detector start/stop controls flow)
    LaunchedEffect(detector) {
        detector.events.collect { event ->
            when (event) {
                is KnockEvent.KnockDetected -> {
                    Log.d(TAG, "UI received KnockDetected, state=$screenState knockCount=${knockCount + 1} amplitude=${event.amplitude}")
                    if (screenState == LockScreenState.LISTENING) {
                        lastKnockAmplitude = event.amplitude
                        knockCount++
                    }
                }
                is KnockEvent.SessionComplete -> {
                    Log.i(TAG, "UI received SessionComplete: ${event.timestamps.size} knocks")
                    val features = FeatureExtractor.extract(event.timestamps)
                    if (features == null) {
                        Log.w(TAG, "Too few knocks, showing try again")
                        screenState = LockScreenState.TOO_FEW_KNOCKS
                        delay(1500)
                        screenState = LockScreenState.LISTENING
                        knockCount = 0
                    } else {
                        Log.d(TAG, "Running classifier with features=${features.toList()}")
                        when (val result = classifier.classify(features)) {
                            is KnockClassifier.Result.Match -> {
                                Log.i(TAG, "=== MATCH! confidence=${result.confidence} ===")
                                screenState = LockScreenState.SUCCESS
                                failureAttempts = 0
                                delay(2000)
                                screenState = LockScreenState.LISTENING
                                knockCount = 0
                            }
                            is KnockClassifier.Result.NoMatch -> {
                                Log.w(TAG, "NO MATCH confidence=${result.confidence} attempt=${result.attempts}/5")
                                failureAttempts = result.attempts
                                screenState = LockScreenState.FAILURE
                                delay(1500)
                                screenState = LockScreenState.LISTENING
                                knockCount = 0
                            }
                            is KnockClassifier.Result.LockedOut -> {
                                Log.e(TAG, "LOCKOUT for ${result.remainingMs}ms")
                                screenState = LockScreenState.LOCKOUT
                                lockoutSeconds = (result.remainingMs / 1000).toInt()
                                while (lockoutSeconds > 0) {
                                    delay(1000)
                                    lockoutSeconds--
                                }
                                classifier.resetLockout()
                                failureAttempts = 0
                                screenState = LockScreenState.LISTENING
                                knockCount = 0
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            Log.d(TAG, "Disposing: stopping detector and closing classifier")
            detector.stop()
            classifier.close()
        }
    }

    LockScreen(
        state = screenState,
        isListening = isListening,
        failureAttempts = failureAttempts,
        lockoutRemainingSeconds = lockoutSeconds,
        knockCount = knockCount,
        lastKnockAmplitude = lastKnockAmplitude,
        onToggleListening = {
            if (isListening) {
                Log.i(TAG, "User pressed STOP")
                detector.stop()
                isListening = false
                knockCount = 0
            } else {
                Log.i(TAG, "User pressed START")
                detector.start()
                isListening = true
            }
        },
        onLongPress = onLongPress
    )
}
