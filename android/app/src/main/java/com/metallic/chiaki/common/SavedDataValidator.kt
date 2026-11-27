// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.common

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.widget.Toast
import com.metallic.chiaki.R
import com.metallic.chiaki.lib.ConnectInfo
import com.metallic.chiaki.lib.ConnectVideoProfile
import com.metallic.chiaki.regist.PsnAccount
import com.metallic.chiaki.lib.RegistInfo
import com.metallic.chiaki.touchcontrols.ControlLayoutStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Validates everything read from storage before it can reach the native library.
 * Failures are recorded in getExternalFilesDir()/app.log and shown as a single,
 * rate-limited warning to the user.
 */
object SavedDataValidator
{
	const val REGIST_KEY_SIZE = 16 // CHIAKI_SESSION_AUTH_SIZE
	const val MORNING_SIZE = 16 // morning[0x10] in ChiakiConnectInfo
	const val ACCOUNT_ID_SIZE = RegistInfo.ACCOUNT_ID_SIZE

	private const val LOG_FILENAME = "app.log"
	private const val MAX_LOG_BYTES = 64 * 1024
	private const val WARNING_INTERVAL_MS = 60_000L

	private val logLock = Any()
	private val lastWarningMs = AtomicLong(-WARNING_INTERVAL_MS)
	@Volatile private var appContext: Context? = null

	fun initialize(context: Context)
	{
		appContext = context.applicationContext
	}

	/** One line per failure, flushed immediately; the file is kept small. */
	fun logFailure(check: String, detail: String? = null)
	{
		val line = "${System.currentTimeMillis()} validation_failed=$check" +
				(detail?.let { " detail=$it" } ?: "") + "\n"
		val context = appContext
		if(context == null)
		{
			Log.w("SavedDataValidator", line.trimEnd())
			return
		}
		synchronized(logLock) {
			try
			{
				val dir = context.getExternalFilesDir(null) ?: context.filesDir
				val file = File(dir, LOG_FILENAME)
				if(file.exists() && file.length() > MAX_LOG_BYTES)
					trimLog(file)
				FileOutputStream(file, true).use { out ->
					out.write(line.toByteArray(Charsets.UTF_8))
					out.flush()
				}
			}
			catch(e: Exception)
			{
				Log.w("SavedDataValidator", "Could not write app.log", e)
			}
		}
	}

	private fun trimLog(file: File)
	{
		val bytes = file.readBytes()
		var start = bytes.size - MAX_LOG_BYTES / 2
		while(start < bytes.size && bytes[start] != '\n'.code.toByte())
			start++
		if(start < bytes.size)
			start++
		file.writeBytes(bytes.copyOfRange(start, bytes.size))
	}

	/** A single, non-blocking warning even when several items are corrupt. */
	fun warn()
	{
		val context = appContext ?: return
		val now = SystemClock.elapsedRealtime()
		val previous = lastWarningMs.get()
		if(now - previous < WARNING_INTERVAL_MS || !lastWarningMs.compareAndSet(previous, now))
			return
		Handler(Looper.getMainLooper()).post {
			try
			{
				Toast.makeText(context, R.string.saved_data_invalid_warning, Toast.LENGTH_LONG).show()
			}
			catch(_: Exception) {}
		}
	}

	fun validHost(host: String?): Boolean
	{
		if(host.isNullOrEmpty() || host.length > 253)
			return false
		return host.all { c ->
			c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z' ||
					c == '.' || c == '-' || c == '_' || c == ':' || c == '[' || c == ']'
		}
	}

	/** 16 bytes, with the unused tail zero-padded as chiaki expects. */
	fun validRegistKey(key: ByteArray?): Boolean
	{
		if(key == null || key.size != REGIST_KEY_SIZE)
			return false
		val lastNonZero = key.indexOfLast { it != 0.toByte() }
		return lastNonZero >= 0 && (lastNonZero until key.size).all { key[it] == 0.toByte() }
	}

	fun validMorning(morning: ByteArray?): Boolean =
		morning != null && morning.size == MORNING_SIZE && morning.any { it != 0.toByte() }

	fun validAccountId(encoded: String?): Boolean
	{
		if(encoded.isNullOrEmpty())
			return false
		return try
		{
			val bytes = Base64.decode(encoded, Base64.DEFAULT)
			bytes.size == ACCOUNT_ID_SIZE && Base64.encodeToString(bytes, Base64.NO_WRAP) == encoded
		}
		catch(_: IllegalArgumentException) { false }
	}

	fun validVideoProfile(profile: ConnectVideoProfile?): Boolean =
		profile != null &&
				profile.width in 16..3840 &&
				profile.height in 16..2160 &&
				(profile.maxFPS == 30 || profile.maxFPS == 60) &&
				profile.bitrate in 2000..50000 &&
				profile.codec.value in 0..2

	fun validLayoutJson(json: String?): Boolean
	{
		if(json == null)
			return true // nothing stored yet, the caller uses its default
		val array = try { JSONArray(json) } catch(_: Exception) { return false }
		for(i in 0 until array.length())
		{
			val profile = array.optJSONObject(i) ?: return false
			if(profile.optString("name", "").length > 100)
				return false
			if(profile.optInt("opacity", -1) !in 10..100)
				return false
			val storedItems = profile.opt("items")
			if(storedItems != null && storedItems !is JSONObject)
				return false
			val items = storedItems as JSONObject?
			val keys = items?.keys()
			if(keys != null)
			{
				while(keys.hasNext())
				{
					val item = items.optJSONObject(keys.next()) ?: return false
					val x = item.optDouble("x", Double.NaN)
					val y = item.optDouble("y", Double.NaN)
					val w = item.optDouble("w", Double.NaN)
					val h = item.optDouble("h", Double.NaN)
					if(!x.isFinite() || !y.isFinite() || !w.isFinite() || !h.isFinite() ||
						x !in 0.0..1.0 || y !in 0.0..1.0 || w !in 0.0..1.0 || h !in 0.0..1.0)
						return false
					if(item.optInt("opacity", -1) !in 10..100)
						return false
				}
			}
		}
		return true
	}

	fun registrationIssue(host: RegisteredHost): String? = when
	{
		!validRegistKey(host.rpRegistKey) -> "registered_host.rp_regist_key"
		!validMorning(host.rpKey) -> "registered_host.rp_key"
		else -> null
	}

	fun connectInfoIssue(info: ConnectInfo): String? = when
	{
		!validHost(info.host) -> "connect_info.host"
		!validRegistKey(info.registKey) -> "connect_info.registKey"
		!validMorning(info.morning) -> "connect_info.morning"
		!validVideoProfile(info.videoProfile) -> "connect_info.videoProfile"
		else -> null
	}

	/** Called once at startup: drop corrupt rows and report every failed check. */
	suspend fun validateOnStartup(context: Context, database: AppDatabase, preferences: Preferences)
	{
		val issues = mutableListOf<String>()

		val registeredHosts = database.safeDbCall("registered_host.getAll", emptyList<RegisteredHost>()) {
			database.registeredHostDao().getAll().first()
		}
		registeredHosts.forEach { host ->
			val issue = registrationIssue(host)
			if(issue != null)
			{
				logFailure(issue)
				issues += issue
				database.safeDbCall("registered_host.delete", Unit) { database.registeredHostDao().delete(host) }
			}
		}

		val manualHosts = database.safeDbCall("manual_host.getAll", emptyList<ManualHost>()) {
			database.manualHostDao().getAll().first()
		}
		manualHosts.forEach { host ->
			if(!validHost(host.host))
			{
				logFailure("manual_host.host")
				issues += "manual_host.host"
				database.safeDbCall("manual_host.delete", Unit) { database.manualHostDao().delete(host) }
			}
		}

		preferences.validateStoredValues().forEach { issue ->
			logFailure(issue)
			issues += issue
		}

		// These helpers remove only the corrupt entry and log the failed check themselves.
		PsnAccount.accountIssue(context)?.let { issues += it }
		ControlLayoutStore(context).validateStored()?.let { issues += it }

		if(issues.isNotEmpty())
			withContext(Dispatchers.Main) { warn() }
	}
}
