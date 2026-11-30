package com.androtask.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.androtask.app.AdsInit
import com.androtask.app.BuildConfig
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

/**
 * Adaptive banner. Shown only on the home screen — never between the user and their PDF.
 * Uses Google's test ad unit until you set your own ID in app/build.gradle.kts.
 *
 * The banner's height is reserved from the first frame, so the list and the "New resume"
 * button don't jump up and then down again when the ad arrives a second or two later.
 */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    if (!BuildConfig.ADS_ENABLED) return
    val context = LocalContext.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val adSize = remember(widthDp) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp) }
    // Only create the AdView once the SDK has finished initialising (see AdsInit).
    val ready by AdsInit.ready.collectAsState()
    Box(modifier.fillMaxWidth().height(adSize.height.dp), contentAlignment = Alignment.Center) {
        if (ready) AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = {
                AdView(context).apply {
                    adUnitId = BuildConfig.ADMOB_BANNER_ID
                    setAdSize(adSize)
                    loadAd(AdRequest.Builder().build())
                }
            },
            onRelease = { it.destroy() },
        )
    }
}
