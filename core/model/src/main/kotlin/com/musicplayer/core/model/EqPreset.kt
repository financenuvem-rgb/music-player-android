package com.musicplayer.core.model

/**
 * Preset de EQ em formato independente do motor (seção 14): ganhos por frequência em dB.
 * Cada motor (audiofx ou EQ próprio) converte para as próprias bandas, de modo que trocar
 * de motor não perde presets.
 */
data class EqPreset(
    val id: Long,
    val name: String,
    val isSystem: Boolean,
    val bands: List<EqBandGain>,
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val balance: Float = 0f,
) {
    val isFlat: Boolean
        get() = bands.all { it.gainDb == 0f } && preampDb == 0f && bassDb == 0f && trebleDb == 0f
}

data class EqBandGain(val frequencyHz: Float, val gainDb: Float)

object EqDefaults {
    /** Centros de banda de oitava (ISO 266) usados pelo EQ próprio de 10 bandas. */
    val TEN_BAND_CENTERS_HZ = floatArrayOf(31.25f, 62.5f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    const val MAX_GAIN_DB = 12f
    const val MIN_GAIN_DB = -12f

    private fun preset(id: Long, name: String, vararg gains: Float) = EqPreset(
        id = id,
        name = name,
        isSystem = true,
        bands = TEN_BAND_CENTERS_HZ.mapIndexed { i, f -> EqBandGain(f, gains[i]) },
    )

    /** Presets de fábrica (seção 14). Nomes são chaves; o texto exibido vem dos recursos de strings. */
    val SYSTEM_PRESETS: List<EqPreset> = listOf(
        preset(-1, "flat", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        preset(-2, "bass", 6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        preset(-3, "vocal", -2f, -2f, -1f, 0f, 2f, 3f, 3f, 2f, 0f, -1f),
        preset(-4, "rock", 4f, 3f, 1f, -1f, -2f, -1f, 1f, 3f, 4f, 4f),
        preset(-5, "acoustic", 3f, 2f, 1f, 1f, 2f, 1f, 2f, 3f, 2f, 1f),
        preset(-6, "car", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        preset(-7, "night", -3f, -2f, -1f, 0f, 1f, 2f, 1f, 0f, -2f, -3f),
    )
}
