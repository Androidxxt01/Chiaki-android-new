// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import com.metallic.chiaki.common.AppDatabase
import com.metallic.chiaki.common.Preferences
import com.metallic.chiaki.common.safeDbFlow

class SettingsViewModel(val database: AppDatabase, val preferences: Preferences): ViewModel()
{
	val registeredHostsCount by lazy {
		database.registeredHostDao().count().safeDbFlow("registered_host.count", 0).asLiveData()
	}

	val bitrateAuto by lazy {
		preferences.bitrateAutoFlow.asLiveData()
	}
}
