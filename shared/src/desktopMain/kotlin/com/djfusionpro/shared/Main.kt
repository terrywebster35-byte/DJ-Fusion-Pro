package com.djfusionpro.shared
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
fun main() = application { Window(onCloseRequest = ::exitApplication, title = "DJ Fusion Pro") { FusionMixer() } }
