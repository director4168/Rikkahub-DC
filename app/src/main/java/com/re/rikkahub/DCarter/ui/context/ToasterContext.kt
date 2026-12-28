/**
 * Original work Copyright (c) rikkahub
 * Modified work Copyright (c) 2026  director_Carter
 */
package com.re.rikkahub.DCarter.ui.context

import androidx.compose.runtime.staticCompositionLocalOf
import me.rerere.ui.toast.ToasterState

val LocalToaster = staticCompositionLocalOf<ToasterState> { error("Not provided") }