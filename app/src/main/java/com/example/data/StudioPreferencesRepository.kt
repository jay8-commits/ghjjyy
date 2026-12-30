package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.BrandPreset
import com.example.model.CardTheme
import com.example.model.ExportBitrate
import com.example.model.ExportFrameRate
import com.example.model.RankingBgmVibe
import com.example.model.RankingFlashStyle
import com.example.model.RhymeMode
import com.example.model.RhymeProject
import com.example.model.ThemeMode
import com.example.render.HostArchetype
import com.example.render.HostStage
import com.example.render.HostTheme
import com.example.render.ViewportTexture
import com.example.tts.ElevenLabsClient
import com.example.tts.ElevenLabsConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "viralcut_studio_prefs")

data class StudioSettings(
    val defaultBitrate: ExportBitrate = ExportBitrate.MBPS_12,
    val defaultFrameRate: ExportFrameRate = ExportFrameRate.FPS_60,
    val defaultWatermark: String = "",
    val lastProjectJson: String? = null,
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = ElevenLabsConfig.DEFAULT_VOICE_ID,
    val elevenLabsModelId: String = ElevenLabsConfig.DEFAULT_MODEL_ID,
    val elevenLabsSpeed: Float = 1.0f,
    val pronunciationDictRaw: String = "FlipTop=Flip Top\nLooney=Loonie",
    val brandPresets: List<BrandPreset> = defaultBrandPresets(),
    val exportSrtEnabled: Boolean = true,
    val freesoundApiKey: String = "",
    val cloudflareAccountId: String = "",
    val cloudflareApiToken: String = "",
    val themeMode: ThemeMode = ThemeMode.DARK_STUDIO,
    val stripExportMetadata: Boolean = true,
    val brandHandle: String = RhymeProject.DEFAULT_RHYME_BRAND_HANDLE,
    val lockBrandHandle: Boolean = true
) {
    fun toElevenLabsConfig(): ElevenLabsConfig = ElevenLabsConfig(
        apiKey = elevenLabsApiKey,
        voiceId = elevenLabsVoiceId,
        modelId = elevenLabsModelId,
        speed = elevenLabsSpeed,
        pronunciationDict = ElevenLabsClient.parsePronunciationDictionary(pronunciationDictRaw)
    )

    companion object {
        fun defaultBrandPresets(): List<BrandPreset> = listOf(
            BrandPreset(
                id = "preset_rhymecheck_ph",
                name = "Rhyme Check PH",
                watermark = "@rhymecheckph",
                fontScale = 1.0f,
                cardTheme = CardTheme.LIGHT,
                bitrate = ExportBitrate.MBPS_12,
                countLabel = "RHYMED SYLS",
                rhymeMode = RhymeMode.FULL_SCHEME,
                beatSynthPreset = "manila_underground_92",
                beatVolume = 0.48f,
                voiceRescue = true,
                brandHandle = RhymeProject.DEFAULT_RHYME_BRAND_HANDLE
            ),
            BrandPreset(
                id = "preset_bars",
                name = "FlipTop Bars",
                watermark = "@BarsPH",
                fontScale = 1.0f,
                cardTheme = CardTheme.LIGHT,
                bitrate = ExportBitrate.MBPS_12
            ),
            BrandPreset(
                id = "preset_recap",
                name = "Dark Recap",
                watermark = "@SineRecapPH",
                fontScale = 1.05f,
                cardTheme = CardTheme.DARK,
                bitrate = ExportBitrate.MBPS_12
            )
        )
    }
}

class StudioPreferencesRepository(private val context: Context) {

    private object Keys {
        val BITRATE = stringPreferencesKey("export_bitrate")
        val FRAMERATE = stringPreferencesKey("export_framerate")
        val WATERMARK = stringPreferencesKey("default_watermark")
        val LAST_PROJECT_JSON = stringPreferencesKey("last_project_json")
        val ELEVEN_API_KEY = stringPreferencesKey("eleven_api_key")
        val ELEVEN_VOICE_ID = stringPreferencesKey("eleven_voice_id")
        val ELEVEN_MODEL_ID = stringPreferencesKey("eleven_model_id")
        val ELEVEN_SPEED = floatPreferencesKey("eleven_speed")
        val PRONUNCIATION_DICT = stringPreferencesKey("pronunciation_dict")
        val BRAND_PRESETS = stringPreferencesKey("brand_presets_json")
        val EXPORT_SRT = booleanPreferencesKey("export_srt_enabled")
        val FREESOUND_API_KEY = stringPreferencesKey("freesound_api_key")
        val CLOUDFLARE_ACCOUNT_ID = stringPreferencesKey("cloudflare_account_id")
        val CLOUDFLARE_API_TOKEN = stringPreferencesKey("cloudflare_api_token")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val STRIP_EXPORT_METADATA = booleanPreferencesKey("strip_export_metadata")
        val BRAND_HANDLE = stringPreferencesKey("brand_handle")
        val LOCK_BRAND_HANDLE = booleanPreferencesKey("lock_brand_handle")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        val bitrate = prefs[Keys.BITRATE]?.let { name ->
            ExportBitrate.entries.firstOrNull { it.name == name }
        } ?: ExportBitrate.MBPS_12
        val fps = prefs[Keys.FRAMERATE]?.let { name ->
            ExportFrameRate.entries.firstOrNull { it.name == name }
        } ?: ExportFrameRate.FPS_60
        val parsedPresets = prefs[Keys.BRAND_PRESETS]?.let(::decodeBrandPresets)
            ?: StudioSettings.defaultBrandPresets()
        val themeMode = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.DARK_STUDIO

        StudioSettings(
            defaultBitrate = bitrate,
            defaultFrameRate = fps,
            defaultWatermark = prefs[Keys.WATERMARK] ?: "",
            lastProjectJson = prefs[Keys.LAST_PROJECT_JSON],
            elevenLabsApiKey = prefs[Keys.ELEVEN_API_KEY] ?: "",
            elevenLabsVoiceId = prefs[Keys.ELEVEN_VOICE_ID] ?: ElevenLabsConfig.DEFAULT_VOICE_ID,
            elevenLabsModelId = prefs[Keys.ELEVEN_MODEL_ID] ?: ElevenLabsConfig.DEFAULT_MODEL_ID,
            elevenLabsSpeed = (prefs[Keys.ELEVEN_SPEED] ?: 1.0f).coerceIn(0.85f, 1.15f),
            pronunciationDictRaw = prefs[Keys.PRONUNCIATION_DICT] ?: "FlipTop=Flip Top\nLooney=Loonie",
            brandPresets = parsedPresets,
            exportSrtEnabled = prefs[Keys.EXPORT_SRT] ?: true,
            freesoundApiKey = prefs[Keys.FREESOUND_API_KEY] ?: "",
            cloudflareAccountId = prefs[Keys.CLOUDFLARE_ACCOUNT_ID] ?: "",
            cloudflareApiToken = prefs[Keys.CLOUDFLARE_API_TOKEN] ?: "",
            themeMode = themeMode,
            stripExportMetadata = prefs[Keys.STRIP_EXPORT_METADATA] ?: true,
            brandHandle = prefs[Keys.BRAND_HANDLE] ?: RhymeProject.DEFAULT_RHYME_BRAND_HANDLE,
            lockBrandHandle = prefs[Keys.LOCK_BRAND_HANDLE] ?: true
        )
    }

    suspend fun saveExportConfig(bitrate: ExportBitrate, frameRate: ExportFrameRate) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.BITRATE] = bitrate.name
            prefs[Keys.FRAMERATE] = frameRate.name
        }
    }

    suspend fun saveExportSrtEnabled(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.EXPORT_SRT] = enabled
        }
    }

    suspend fun saveStripExportMetadata(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.STRIP_EXPORT_METADATA] = enabled
        }
    }

    suspend fun saveThemeMode(mode: ThemeMode) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun saveDefaultWatermark(watermark: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.WATERMARK] = watermark
        }
    }

    suspend fun saveBrandHandleSettings(brandHandle: String, lockBrandHandle: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.BRAND_HANDLE] = brandHandle.trim()
            prefs[Keys.LOCK_BRAND_HANDLE] = lockBrandHandle
        }
    }

    suspend fun saveLastProjectJson(json: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LAST_PROJECT_JSON] = json
        }
    }

    suspend fun saveBrandPresets(presets: List<BrandPreset>) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.BRAND_PRESETS] = encodeBrandPresets(presets)
        }
    }

    suspend fun saveFreesoundApiKey(apiKey: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.FREESOUND_API_KEY] = apiKey.trim()
        }
    }

    suspend fun saveCloudflareCredentials(accountId: String, apiToken: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.CLOUDFLARE_ACCOUNT_ID] = accountId.trim()
            prefs[Keys.CLOUDFLARE_API_TOKEN] = apiToken.trim()
        }
    }

    suspend fun saveElevenLabsSettings(
        apiKey: String,
        voiceId: String,
        modelId: String,
        speed: Float,
        pronunciationDictRaw: String
    ) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.ELEVEN_API_KEY] = apiKey.trim()
            prefs[Keys.ELEVEN_VOICE_ID] = voiceId.trim().ifBlank { ElevenLabsConfig.DEFAULT_VOICE_ID }
            prefs[Keys.ELEVEN_MODEL_ID] = modelId.trim().ifBlank { ElevenLabsConfig.DEFAULT_MODEL_ID }
            prefs[Keys.ELEVEN_SPEED] = speed.coerceIn(0.85f, 1.15f)
            prefs[Keys.PRONUNCIATION_DICT] = pronunciationDictRaw
        }
    }

    private fun encodeBrandPresets(list: List<BrandPreset>): String {
        val arr = JSONArray()
        list.forEach { preset ->
            arr.put(JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("watermark", preset.watermark)
                put("fontScale", preset.fontScale.toDouble())
                put("cardTheme", preset.cardTheme.jsonValue)
                put("bitrate", preset.bitrate.name)
                put("hostMascotEnabled", preset.hostMascotEnabled)
                put("hostArchetype", preset.hostArchetype.jsonValue)
                put("hostTheme", preset.hostTheme?.jsonValue ?: "auto")
                put("hostStage", preset.hostStage?.jsonValue ?: "auto")
                put("heavyEditPolish", preset.heavyEditPolish)
                put("hostRoamingEnabled", preset.hostRoamingEnabled)
                put("autoTeaserEnabled", preset.autoTeaserEnabled)
                put("freezeSpotlightEnabled", preset.freezeSpotlightEnabled)
                put("cardTakeoverEnabled", preset.cardTakeoverEnabled)
                put("viewportTexture", preset.viewportTexture.jsonValue)
                put("autoProceduralBgm", preset.autoProceduralBgm)
                put("stripExportMetadata", preset.stripExportMetadata)
                put("clipAudioPitch", preset.clipAudioPitch.toDouble())
                put("clipPitchAutoVary", preset.clipPitchAutoVary)
                put("clipPlaybackSpeed", preset.clipPlaybackSpeed.toDouble())
                put("clipAntiMusicEq", preset.clipAntiMusicEq)
                put("visualShieldEnabled", preset.visualShieldEnabled)
                put("flashStyle", preset.flashStyle.jsonValue)
                put("showEmptyRankSlots", preset.showEmptyRankSlots)
                put("cleanMinimalFrame", preset.cleanMinimalFrame)
                put("bgmVibe", preset.bgmVibe.jsonValue)
                put("brandWatermark", preset.brandWatermark)
                put("autoVaultBgm", preset.autoVaultBgm)
                preset.kineticBottomCaptions?.let { put("kineticBottomCaptions", it) }
                put("ttsSpeed", preset.ttsSpeed.toDouble())
                put("allowProceduralBgmFallback", preset.allowProceduralBgmFallback)
                put("videoColorBoost", preset.videoColorBoost)
                put("countLabel", preset.countLabel)
                preset.rhymeMode?.let { put("rhymeMode", it.jsonValue) }
                put("beatSynthPreset", preset.beatSynthPreset)
                put("beatVolume", preset.beatVolume.toDouble())
                put("voiceRescue", preset.voiceRescue)
                put("brandHandle", preset.brandHandle)
            })
        }
        return arr.toString()
    }

    private fun decodeBrandPresets(raw: String): List<BrandPreset>? {
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BrandPreset>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list += BrandPreset(
                    id = o.optString("id").ifBlank { "preset_$i" },
                    name = o.optString("name", "Channel ${i + 1}"),
                    watermark = o.optString("watermark", ""),
                    fontScale = o.optDouble("fontScale", 1.0).toFloat().coerceIn(0.8f, 1.3f),
                    cardTheme = CardTheme.fromJson(o.optString("cardTheme", "light")),
                    bitrate = ExportBitrate.entries.firstOrNull { it.name == o.optString("bitrate") }
                        ?: ExportBitrate.MBPS_12,
                    hostMascotEnabled = o.optBoolean("hostMascotEnabled", false),
                    hostArchetype = HostArchetype.fromJson(o.optString("hostArchetype", "")),
                    hostTheme = HostTheme.fromJsonOrNull(o.optString("hostTheme", "")),
                    hostStage = HostStage.fromJsonOrNull(o.optString("hostStage", "")),
                    heavyEditPolish = o.optBoolean("heavyEditPolish", false),
                    hostRoamingEnabled = o.optBoolean("hostRoamingEnabled", false),
                    autoTeaserEnabled = o.optBoolean("autoTeaserEnabled", false),
                    freezeSpotlightEnabled = o.optBoolean("freezeSpotlightEnabled", false),
                    cardTakeoverEnabled = o.optBoolean("cardTakeoverEnabled", false),
                    viewportTexture = ViewportTexture.fromJson(o.optString("viewportTexture", "")),
                    autoProceduralBgm = o.optBoolean("autoProceduralBgm", false),
                    stripExportMetadata = o.optBoolean("stripExportMetadata", true),
                    clipAudioPitch = o.optDouble("clipAudioPitch", 1.0).toFloat().coerceIn(0.85f, 1.15f),
                    clipPitchAutoVary = o.optBoolean("clipPitchAutoVary", false),
                    clipPlaybackSpeed = o.optDouble("clipPlaybackSpeed", 1.0).toFloat().coerceIn(1.0f, 1.08f),
                    clipAntiMusicEq = o.optBoolean("clipAntiMusicEq", false),
                    visualShieldEnabled = o.optBoolean("visualShieldEnabled", false),
                    flashStyle = RankingFlashStyle.fromJson(o.optString("flashStyle", "black")),
                    showEmptyRankSlots = o.optBoolean("showEmptyRankSlots", false),
                    cleanMinimalFrame = o.optBoolean("cleanMinimalFrame", false),
                    bgmVibe = RankingBgmVibe.fromJson(o.optString("bgmVibe", "default")),
                    brandWatermark = o.optString("brandWatermark", "").trim(),
                    autoVaultBgm = o.optBoolean("autoVaultBgm", false),
                    kineticBottomCaptions = if (o.has("kineticBottomCaptions") && !o.isNull("kineticBottomCaptions")) {
                        o.optBoolean("kineticBottomCaptions")
                    } else null,
                    ttsSpeed = o.optDouble("ttsSpeed", 1.12).toFloat().coerceIn(0.85f, 1.35f),
                    allowProceduralBgmFallback = o.optBoolean("allowProceduralBgmFallback", true),
                    videoColorBoost = o.optBoolean("videoColorBoost", false),
                    countLabel = o.optString("countLabel", "RHYMED SYLS").ifBlank { "RHYMED SYLS" },
                    rhymeMode = RhymeMode.fromJson(o.optString("rhymeMode", "")),
                    beatSynthPreset = o.optString("beatSynthPreset", "").trim(),
                    beatVolume = o.optDouble("beatVolume", 0.48).toFloat().coerceIn(0f, 1f),
                    voiceRescue = o.optBoolean("voiceRescue", true),
                    brandHandle = o.optString("brandHandle", RhymeProject.DEFAULT_RHYME_BRAND_HANDLE)
                )
            }
            list
        } catch (_: Exception) {
            null
        }
    }
}
