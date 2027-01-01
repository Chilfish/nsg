package info.skyblond.nsp.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/** Shared Material 3 emphasized motion curves and durations. */
object Motion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    const val DurationShort = 180
    const val DurationMedium = 300
}
