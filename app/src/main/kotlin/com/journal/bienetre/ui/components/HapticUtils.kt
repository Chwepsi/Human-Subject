package com.journal.bienetre.ui.components

import android.view.HapticFeedbackConstants
import android.view.View

fun performSelectionHaptic(view: View) {
  view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
}

fun performConfirmHaptic(view: View) {
  if (!view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)) {
    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
  }
}

fun performRejectHaptic(view: View) {
  if (!view.performHapticFeedback(HapticFeedbackConstants.REJECT)) {
    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
  }
}
