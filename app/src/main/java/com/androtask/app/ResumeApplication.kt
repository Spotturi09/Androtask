package com.androtask.app

import android.app.Application
import com.androtask.app.ai.FirebaseAi
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

class ResumeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // AI Pro: App Check must be in place before the first Firebase AI request. No-op without google-services.json.
        FirebaseAi.installAppCheck(this)
    }
}

/**
 * Starts the Ads SDK lazily: the banner calls [start] after Home has drawn its first frame, so
 * SDK and WebView set-up never compete with app start-up, and screens without ads (a job
 * shared straight into the editor) never pay for it.
 *
 * The SDK must finish initialising before any AdView is created or loaded. Creating a banner
 * while MobileAds.initialize() is still running on a background thread deadlocks: the SDK holds
 * an internal lock while waiting for WebView setup on the main thread, and the main thread
 * blocks on that lock inside AdView.loadAd(). So the banner waits for [ready].
 */
object AdsInit {
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val started = AtomicBoolean(false)

    fun start(app: Application) {
        // Only the real app shows ads; UI tests run with a plain Application.
        if (!BuildConfig.ADS_ENABLED || app !is ResumeApplication || !started.compareAndSet(false, true)) return
        Thread({
            MobileAds.initialize(app) { _ready.value = true }
        }, "ads-init").start()
    }
}
