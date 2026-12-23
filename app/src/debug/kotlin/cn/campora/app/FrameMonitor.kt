package cn.campora.app

import android.util.Log
import android.view.Window
import androidx.metrics.performance.JankStats

internal class FrameMonitor(window: Window) {
    private var frames = 0
    private var janky = 0
    private var maxUiNanos = 0L
    private val tracker = JankStats.createAndTrack(window) { frame ->
        frames++
        if (frame.isJank) janky++
        maxUiNanos = maxOf(maxUiNanos, frame.frameDurationUiNanos)
        if (frames == 120) {
            Log.d("CampusMotion", "frames=$frames janky=$janky maxUiMs=" + (maxUiNanos / 1_000_000.0))
            frames = 0; janky = 0; maxUiNanos = 0L
        }
    }

    fun setEnabled(enabled: Boolean) {
        tracker.isTrackingEnabled = enabled
    }
}
