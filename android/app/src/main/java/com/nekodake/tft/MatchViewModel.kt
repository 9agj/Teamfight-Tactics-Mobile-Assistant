package com.nekodake.tft

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

/** Activity and overlay-facing adapter; all mutations remain centralized in MatchStore. */
class MatchViewModel(application: Application) : AndroidViewModel(application) {
    val store = (application as TftApplication).store
    val state: StateFlow<MatchSnapshot> = store.snapshot

    fun update(transform: (MatchSnapshot) -> MatchSnapshot) = store.update(transform)
    fun newMatch() = store.resetMatch()
    fun setManualCorrection(value: String?) = store.setManualCorrection(value)
    fun setCaptureActive(value: Boolean) = store.setCaptureActive(value)
    fun setOverlayEnabled(value: Boolean) = store.setOverlayEnabled(value)
}
