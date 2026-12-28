package com.panelark.demo

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController { App(PanelarkConfig.SERVER_URL.replace("10.0.2.2", "localhost")) }

fun openPreview(link: String) { previewLink = link }
