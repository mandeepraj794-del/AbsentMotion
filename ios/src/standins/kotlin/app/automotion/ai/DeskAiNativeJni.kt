@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.automotion.ai

import app.automotion.ios.*
import app.automotion.ios.engine.*

internal object DeskAiNativeJni {
    fun nativeCutoutPixels(handle: Long, pixels: IntArray, width: Int, height: Int, size: Int): Int = jni { Java_app_automotion_ai_DeskAiNative_nativeCutoutPixels(jniEnv, null, handle, i(pixels), width, height, size) }
    fun nativeCaptionCpu(): Boolean = jni { Java_app_automotion_ai_DeskAiNative_nativeCaptionCpu(jniEnv, null).jni() }
}
