package com.mineclean.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class OutputQuality(val factor: Float, val label: String) {
    LOW(0.6f, "Smaller file"), ORIGINAL(1f, "Match original"), HIGH(1.5f, "Higher bitrate")
}
enum class OutputResolution(val maxShortSide: Int, val label: String) {
    ORIGINAL(0, "Original"), P1080(1080, "1080p"), P720(720, "720p")
}
enum class ExportFps(val fps: Int, val label: String) {
    ORIGINAL(0, "Original"), F30(30, "30 fps cap"), F24(24, "24 fps cap")
}
enum class FillQuality(val scale: Float, val radius: Double, val label: String) {
    FAST(0.5f, 3.0, "Fast"), BALANCED(0.75f, 4.0, "Balanced"), BEST(1f, 5.0, "Best")
}
enum class ThemeMode(val label: String) { DARK("Dark"), AMOLED("AMOLED black") }

data class AppSettings(
    val quality: OutputQuality = OutputQuality.ORIGINAL,
    val resolution: OutputResolution = OutputResolution.ORIGINAL,
    val fps: ExportFps = ExportFps.ORIGINAL,
    val hardware: Boolean = true,
    val fill: FillQuality = FillQuality.BALANCED,
    val trackingStride: Int = 2,
    val theme: ThemeMode = ThemeMode.DARK
)

private val Context.store by preferencesDataStore("mineclean_settings")

class SettingsRepository(private val ctx: Context) {
    private val kQ = stringPreferencesKey("quality")
    private val kR = stringPreferencesKey("resolution")
    private val kF = stringPreferencesKey("fps")
    private val kH = booleanPreferencesKey("hardware")
    private val kFill = stringPreferencesKey("fill")
    private val kT = intPreferencesKey("stride")
    private val kTheme = stringPreferencesKey("theme")

    private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: def

    val flow: Flow<AppSettings> = ctx.store.data.map { p ->
        AppSettings(
            enumOr(p[kQ], OutputQuality.ORIGINAL), enumOr(p[kR], OutputResolution.ORIGINAL),
            enumOr(p[kF], ExportFps.ORIGINAL), p[kH] ?: true, enumOr(p[kFill], FillQuality.BALANCED),
            (p[kT] ?: 2).coerceIn(1, 4), enumOr(p[kTheme], ThemeMode.DARK)
        )
    }

    suspend fun update(block: (AppSettings) -> AppSettings) {
        val n = block(flow.first())
        ctx.store.edit {
            it[kQ] = n.quality.name; it[kR] = n.resolution.name; it[kF] = n.fps.name
            it[kH] = n.hardware; it[kFill] = n.fill.name; it[kT] = n.trackingStride; it[kTheme] = n.theme.name
        }
    }
}
