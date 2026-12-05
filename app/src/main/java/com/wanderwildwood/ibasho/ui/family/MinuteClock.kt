package com.wanderwildwood.ibasho.ui.family

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.wanderwildwood.ibasho.family.HomeLogic
import kotlinx.coroutines.delay

/**
 * The time now, taken again at each new minute while the screen shows, and each time it comes
 * back. Lines that say how long ago a place was read it, so "15 min ago" does not stay put on a
 * home screen left open (hunt 12-05). Once a minute is cheap on e-ink: only lines whose words
 * change are drawn again.
 */
@Composable
internal fun rememberMinuteClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(HomeLogic.untilNextMinute(now))
            }
        }
    }
    return now
}
