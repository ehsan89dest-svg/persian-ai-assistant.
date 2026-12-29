package com.oncillaai.tinyava.data

enum class AvaPersianVoice(val onnxId: Long, val labelFa: String, val subtitleFa: String) {
    PARISA(0L, "پریسا", "صدای فارسی"),
    MANA(2L, "مانا", "صدای طبیعی استودیویی"),
}

data class DictEntry(
    val source: String,
    val replacement: String,
    val note: String = "",
)

data class SettingsState(
    val persianVoice: AvaPersianVoice = AvaPersianVoice.PARISA,
    val speed: Float = 1.2f,
    val pitchSemitones: Float = 0.0f,
    val pitchRange: Float = 1.05f,
    val convertNumbers: Boolean = true,
    val enableEnglishVoice: Boolean = false,
    val convertEnglishUi: Boolean = true,
    val enablePhraseCache: Boolean = true,
    val customDictionary: List<DictEntry> = emptyList(),
)
