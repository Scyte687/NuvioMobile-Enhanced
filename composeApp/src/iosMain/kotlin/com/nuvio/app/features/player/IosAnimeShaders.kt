package com.nuvio.app.features.player

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.writeToFile

/**
 * iOS counterpart of the Android `AnimeShaders` helper: prepares the bundled
 * Anime4K shaders as real files so the Swift mpv bridge can point
 * `glsl-shaders` at them. The shader set, ordering and the upscale target
 * condition mirror the Android implementation exactly.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalResourceApi::class)
internal object IosAnimeShaders {
    private const val RESOURCE_DIR = "files/anime4k"
    private const val RESTORE_SHADER = "Anime4K_Restore_CNN_S.glsl"
    private const val DARKEN_SHADER = "Anime4K_Darken_HQ.glsl"
    private const val THIN_SHADER = "Anime4K_Thin_HQ.glsl"
    private const val UPSCALE_SHADER = "Anime4K_Upscale_CNN_x2_S.glsl"
    private const val FINAL_SHARPEN_SHADER = "Nuvio_Line_Sharpen.glsl"
    private const val UPSCALE_CONDITION = "//!WHEN OUTPUT.w MAIN.w / 1.200 > OUTPUT.h MAIN.h / 1.200 > *"

    fun shaderNames(upscaleEnabled: Boolean, lineSharpenEnabled: Boolean): List<String> = buildList {
        if (lineSharpenEnabled) addAll(listOf(RESTORE_SHADER, DARKEN_SHADER, THIN_SHADER))
        if (upscaleEnabled) add(UPSCALE_SHADER)
        if (lineSharpenEnabled) add(FINAL_SHARPEN_SHADER)
    }

    suspend fun shaderPaths(upscaleEnabled: Boolean, lineSharpenEnabled: Boolean): List<String> {
        val names = shaderNames(upscaleEnabled, lineSharpenEnabled)
        if (names.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val directory = NSTemporaryDirectory().trimEnd('/') + "/anime4k"
            NSFileManager.defaultManager.createDirectoryAtPath(
                directory,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            names.mapNotNull { name ->
                runCatching {
                    var source = Res.readBytes("$RESOURCE_DIR/$name").decodeToString()
                    if (name == UPSCALE_SHADER) source = withMinimumUpscaleTarget(source)
                    val path = "$directory/$name"
                    val written = NSString.create(string = source).writeToFile(
                        path,
                        atomically = true,
                        encoding = NSUTF8StringEncoding,
                        error = null,
                    )
                    if (written) path else null
                }.getOrNull()
            }
        }
    }

    private fun withMinimumUpscaleTarget(source: String): String {
        val condition = "$UPSCALE_CONDITION " +
            "2560 MAIN.w / 1.200 > 1440 MAIN.h / 1.200 > * + " +
            "1440 MAIN.w / 1.200 > 2560 MAIN.h / 1.200 > * + 0 >"
        return source.replace(UPSCALE_CONDITION + "\n", condition + "\n")
    }
}
