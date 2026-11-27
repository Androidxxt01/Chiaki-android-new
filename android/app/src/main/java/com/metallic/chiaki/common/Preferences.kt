// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.common

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager
import com.metallic.chiaki.R
import com.metallic.chiaki.lib.Codec
import com.metallic.chiaki.lib.ConnectVideoProfile
import com.metallic.chiaki.lib.VideoFPSPreset
import com.metallic.chiaki.lib.VideoResolutionPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

class Preferences(context: Context)
{
	enum class Resolution(val value: String, @StringRes val title: Int, val preset: VideoResolutionPreset)
	{
		RES_360P("360p", R.string.preferences_resolution_title_360p, VideoResolutionPreset.RES_360P),
		RES_540P("540p", R.string.preferences_resolution_title_540p, VideoResolutionPreset.RES_540P),
		RES_720P("720p", R.string.preferences_resolution_title_720p, VideoResolutionPreset.RES_720P),
		RES_1080P("1080p", R.string.preferences_resolution_title_1080p, VideoResolutionPreset.RES_1080P),
	}

	enum class FPS(val value: String, @StringRes val title: Int, val preset: VideoFPSPreset)
	{
		FPS_30("30", R.string.preferences_fps_title_30, VideoFPSPreset.FPS_30),
		FPS_60("60", R.string.preferences_fps_title_60, VideoFPSPreset.FPS_60)
	}

	enum class Codec(val value: String, @StringRes val title: Int, val codec: com.metallic.chiaki.lib.Codec)
	{
		CODEC_H264("h264", R.string.preferences_codec_title_h264, com.metallic.chiaki.lib.Codec.CODEC_H264),
		CODEC_H265("h265", R.string.preferences_codec_title_h265, com.metallic.chiaki.lib.Codec.CODEC_H265)
	}

	companion object
	{
		val resolutionDefault = Resolution.RES_720P
		val resolutionAll = Resolution.values()
		val fpsDefault = FPS.FPS_60
		val fpsAll = FPS.values()
		val codecDefault = Codec.CODEC_H265
		val codecAll = Codec.values()
	}

	private val appContext = context.applicationContext

	init
	{
		SavedDataValidator.initialize(appContext)
	}

	private val sharedPreferences: SharedPreferences = try
	{
		PreferenceManager.getDefaultSharedPreferences(appContext)
	}
	catch(e: Exception)
	{
		SavedDataValidator.logFailure("preferences.open", "fallback to private prefs")
		SavedDataValidator.warn()
		appContext.getSharedPreferences("chiaki_preferences_fallback", Context.MODE_PRIVATE)
	}

	private fun <T> safeRead(key: String, default: T, read: () -> T): T =
		try
		{
			read()
		}
		catch(e: Exception)
		{
			try { sharedPreferences.edit().remove(key).apply() } catch(_: Exception) {}
			SavedDataValidator.logFailure("preferences.$key", "read failed")
			SavedDataValidator.warn()
			default
		}

	private val sharedPreferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
		when(key)
		{
			resolutionKey -> _bitrateAutoFlow.value = bitrateAuto
		}
	}.also {
		try { sharedPreferences.registerOnSharedPreferenceChangeListener(it) } catch(_: Exception) {}
	}

	private val resources = appContext.resources

	val discoveryEnabledKey get() = resources.getString(R.string.preferences_discovery_enabled_key)
	var discoveryEnabled
		get() = safeRead(discoveryEnabledKey, true) { sharedPreferences.getBoolean(discoveryEnabledKey, true) }
		set(value) { sharedPreferences.edit().putBoolean(discoveryEnabledKey, value).apply() }

	val onScreenControlsEnabledKey get() = resources.getString(R.string.preferences_on_screen_controls_enabled_key)
	var onScreenControlsEnabled
		get() = safeRead(onScreenControlsEnabledKey, true) { sharedPreferences.getBoolean(onScreenControlsEnabledKey, true) }
		set(value) { sharedPreferences.edit().putBoolean(onScreenControlsEnabledKey, value).apply() }

	val onScreenControlsGamepadModeKey get() = resources.getString(R.string.preferences_on_screen_controls_gamepad_mode_key)
	var onScreenControlsGamepadMode: String
		get() = safeRead(onScreenControlsGamepadModeKey, "always") {
			sharedPreferences.getString(onScreenControlsGamepadModeKey, "always") ?: "always"
		}
		set(value) { sharedPreferences.edit().putString(onScreenControlsGamepadModeKey, value).apply() }

	val touchpadOnlyEnabledKey get() = resources.getString(R.string.preferences_touchpad_only_enabled_key)
	var touchpadOnlyEnabled
		get() = safeRead(touchpadOnlyEnabledKey, false) { sharedPreferences.getBoolean(touchpadOnlyEnabledKey, false) }
		set(value) { sharedPreferences.edit().putBoolean(touchpadOnlyEnabledKey, value).apply() }

	val rumbleEnabledKey get() = resources.getString(R.string.preferences_rumble_enabled_key)
	var rumbleEnabled
		get() = safeRead(rumbleEnabledKey, true) { sharedPreferences.getBoolean(rumbleEnabledKey, true) }
		set(value) { sharedPreferences.edit().putBoolean(rumbleEnabledKey, value).apply() }

	val motionEnabledKey get() = resources.getString(R.string.preferences_motion_enabled_key)
	var motionEnabled
		get() = safeRead(motionEnabledKey, true) { sharedPreferences.getBoolean(motionEnabledKey, true) }
		set(value) { sharedPreferences.edit().putBoolean(motionEnabledKey, value).apply() }

	val buttonHapticEnabledKey get() = resources.getString(R.string.preferences_button_haptic_enabled_key)
	var buttonHapticEnabled
		get() = safeRead(buttonHapticEnabledKey, true) { sharedPreferences.getBoolean(buttonHapticEnabledKey, true) }
		set(value) { sharedPreferences.edit().putBoolean(buttonHapticEnabledKey, value).apply() }

	val logVerboseKey get() = resources.getString(R.string.preferences_log_verbose_key)
	var logVerbose
		get() = safeRead(logVerboseKey, false) { sharedPreferences.getBoolean(logVerboseKey, false) }
		set(value) { sharedPreferences.edit().putBoolean(logVerboseKey, value).apply() }

	val swapCrossMoonKey get() = resources.getString(R.string.preferences_swap_cross_moon_key)
	var swapCrossMoon
		get() = safeRead(swapCrossMoonKey, false) { sharedPreferences.getBoolean(swapCrossMoonKey, false) }
		set(value) { sharedPreferences.edit().putBoolean(swapCrossMoonKey, value).apply() }

	val resolutionKey get() = resources.getString(R.string.preferences_resolution_key)
	var resolution
		get() = safeRead(resolutionKey, resolutionDefault.value) {
			sharedPreferences.getString(resolutionKey, resolutionDefault.value) ?: resolutionDefault.value
		}.let { value -> Resolution.values().firstOrNull { it.value == value } ?: resolutionDefault }
		set(value) { sharedPreferences.edit().putString(resolutionKey, value.value).apply() }

	val fpsKey get() = resources.getString(R.string.preferences_fps_key)
	var fps
		get() = safeRead(fpsKey, fpsDefault.value) {
			sharedPreferences.getString(fpsKey, fpsDefault.value) ?: fpsDefault.value
		}.let { value -> FPS.values().firstOrNull { it.value == value } ?: fpsDefault }
		set(value) { sharedPreferences.edit().putString(fpsKey, value.value).apply() }

	fun validateBitrate(bitrate: Int) = max(2000, min(50000, bitrate))
	val bitrateKey get() = resources.getString(R.string.preferences_bitrate_key)
	var bitrate
		get() = safeRead(bitrateKey, 0) { sharedPreferences.getInt(bitrateKey, 0) }
			.let { if(it == 0) null else validateBitrate(it) }
		set(value) { sharedPreferences.edit().putInt(bitrateKey, if(value != null) validateBitrate(value) else 0).apply() }
	val bitrateAuto get() = videoProfileDefaultBitrate.bitrate
	private val _bitrateAutoFlow by lazy { MutableStateFlow(bitrateAuto) }
	val bitrateAutoFlow: StateFlow<Int> get() = _bitrateAutoFlow.asStateFlow()

	val codecKey get() = resources.getString(R.string.preferences_codec_key)
	var codec
		get() = safeRead(codecKey, codecDefault.value) {
			sharedPreferences.getString(codecKey, codecDefault.value) ?: codecDefault.value
		}.let { value -> Codec.values().firstOrNull { it.value == value } ?: codecDefault }
		set(value) { sharedPreferences.edit().putString(codecKey, value.value).apply() }

	private val videoProfileDefaultBitrate get() = ConnectVideoProfile.preset(resolution.preset, fps.preset, codec.codec)
	val videoProfile get() = videoProfileDefaultBitrate.let {
		val bitrate = bitrate
		if(bitrate == null)
			it
		else
			it.copy(bitrate = bitrate)
	}

	/** Returns the keys of invalid stored values; each of them is removed. */
	fun validateStoredValues(): List<String>
	{
		val issues = mutableListOf<String>()

		val resolution = safeRead(resolutionKey, null as String?) { sharedPreferences.getString(resolutionKey, null) }
		if(resolution != null && Resolution.values().none { it.value == resolution })
			invalidate(resolutionKey, issues)

		val fps = safeRead(fpsKey, null as String?) { sharedPreferences.getString(fpsKey, null) }
		if(fps != null && FPS.values().none { it.value == fps })
			invalidate(fpsKey, issues)

		val codec = safeRead(codecKey, null as String?) { sharedPreferences.getString(codecKey, null) }
		if(codec != null && Codec.values().none { it.value == codec })
			invalidate(codecKey, issues)

		val bitrate = safeRead(bitrateKey, 0) { sharedPreferences.getInt(bitrateKey, 0) }
		if(bitrate != 0 && bitrate !in 2000..50000)
			invalidate(bitrateKey, issues)

		val mode = safeRead(onScreenControlsGamepadModeKey, null as String?) {
			sharedPreferences.getString(onScreenControlsGamepadModeKey, null)
		}
		if(mode != null && mode !in setOf("always", "hide", "dim"))
			invalidate(onScreenControlsGamepadModeKey, issues)

		return issues
	}

	private fun invalidate(key: String, issues: MutableList<String>)
	{
		try { sharedPreferences.edit().remove(key).apply() } catch(_: Exception) {}
		issues += "preferences.$key"
	}
}
