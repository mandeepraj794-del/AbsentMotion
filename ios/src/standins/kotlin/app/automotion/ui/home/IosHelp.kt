@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.automotion.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.automotion.R

import app.automotion.ui.theme.Am
import java.io.File
import platform.Foundation.NSURL
import platform.WebKit.WKWebView

private operator fun NSURL.plus(anchor: String?): NSURL = anchor?.let { NSURL.URLWithString("#$it", relativeToURL = this) } ?: this
