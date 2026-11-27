// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.metallic.chiaki.common.SavedDataValidator
import org.json.JSONObject

/** A layout stores normalized top-left coordinates and normalized dimensions. */
data class ControlLayoutItem(
	var x: Float,
	var y: Float,
	var width: Float,
	var height: Float,
	var opacity: Int = 100
)
data class ControlLayoutProfile(
	var name: String,
	var opacity: Int = 75,
	val items: MutableMap<String, ControlLayoutItem> = mutableMapOf()
)

class ControlLayoutStore(context: Context) {
	private val appContext = context.applicationContext

	init { SavedDataValidator.initialize(appContext) }

	private val preferences: SharedPreferences = try {
		PreferenceManager.getDefaultSharedPreferences(appContext)
	} catch(_: Exception) {
		SavedDataValidator.logFailure("preferences.open", "fallback to private prefs")
		SavedDataValidator.warn()
		appContext.getSharedPreferences("chiaki_preferences_fallback", Context.MODE_PRIVATE)
	}
    private val key = "virtual_controls_layout_profiles"
    private val activeKey = "virtual_controls_active_profile"

	private fun invalidate(key: String, label: String) {
		try { preferences.edit().remove(key).apply() } catch(_: Exception) {}
		SavedDataValidator.logFailure(label, "invalid value removed")
		SavedDataValidator.warn()
	}

	private fun read(key: String, default: String?): String? = try {
		preferences.getString(key, default)
	} catch(_: Exception) {
		invalidate(key, "preferences.$key")
		null
	}

	fun profiles(): MutableList<ControlLayoutProfile> {
		val json = read(key, null) ?: return mutableListOf()
		if(!SavedDataValidator.validLayoutJson(json)) {
			invalidate(key, "preferences.$key")
			return mutableListOf()
		}
		return try {
			val array = org.json.JSONArray(json)
			MutableList(array.length()) { index ->
				val entry = array.getJSONObject(index)
				val items = mutableMapOf<String, ControlLayoutItem>()
				val itemObject = entry.optJSONObject("items") ?: JSONObject()
				itemObject.keys().forEach { id -> itemObject.optJSONObject(id)?.let { item ->
					items[id] = ControlLayoutItem(
						item.optDouble("x").toFloat(), item.optDouble("y").toFloat(),
						item.optDouble("w").toFloat(), item.optDouble("h").toFloat(),
						item.optInt("opacity", 100).coerceIn(10, 100)
					)
				} }
				ControlLayoutProfile(entry.optString("name", "Layout ${index + 1}"), entry.optInt("opacity", 75).coerceIn(10, 100), items)
			}
		} catch(_: Exception) {
			invalidate(key, "preferences.$key")
			mutableListOf()
		}
	}

	fun save(profiles: List<ControlLayoutProfile>, active: String) {
		val array = org.json.JSONArray()
		profiles.forEach { profile ->
			val items = JSONObject()
			profile.items.forEach { (id, item) -> items.put(id, JSONObject().put("x", item.x).put("y", item.y).put("w", item.width).put("h", item.height).put("opacity", item.opacity)) }
			array.put(JSONObject().put("name", profile.name).put("opacity", profile.opacity).put("items", items))
		}
		try {
			preferences.edit().putString(key, array.toString()).putString(activeKey, active).apply()
		} catch(_: Exception) {
			SavedDataValidator.logFailure("preferences.$key", "write failed")
			SavedDataValidator.warn()
		}
	}
	fun activeName(): String {
		val name = read(activeKey, "Padrão") ?: return "Padrão"
		if(name.length > 100 || name.isBlank()) {
			invalidate(activeKey, "preferences.$activeKey")
			return "Padrão"
		}
		return name
	}

	/** Removes malformed entries one key at a time, logging each failed check. */
	fun validateStored(): String? {
		var issue: String? = null
		val json = read(key, null)
		if(json != null && !SavedDataValidator.validLayoutJson(json)) {
			invalidate(key, "preferences.$key")
			issue = "preferences.$key"
		}
		val active = read(activeKey, "Padrão")
		if(active != null && (active.length > 100 || active.isBlank())) {
			invalidate(activeKey, "preferences.$activeKey")
			issue = issue ?: "preferences.$activeKey"
		}
		return issue
	}
}
