package com.marfeel.compass.features

import android.content.SharedPreferences
import androidx.core.content.edit

internal const val SDK_FEATURES_REFRESH_MS = 30 * 60 * 1000L

/**
 * The settings of a site as the server last answered them, kept per account, and the
 * time of the last attempt to read them. Synchronous, as SharedPreferences is.
 *
 * Two keys per account:
 *  - `hascdp_${account}`  → Boolean, written only by an answer
 *  - `attempt_${account}` → Long (ms), written by every attempt, failed or not
 */
internal class SdkFeaturesStore(
	private val prefs: SharedPreferences,
	private val clock: () -> Long = System::currentTimeMillis
) {
	private fun hasCdpKey(account: String) = "hascdp_$account"
	private fun attemptKey(account: String) = "attempt_$account"

	/** The last answer of any age, or `null` when the server never answered for this account. */
	fun read(account: String?): Boolean? {
		if (account.isNullOrEmpty()) return null
		return try {
			val key = hasCdpKey(account)
			if (prefs.contains(key)) prefs.getBoolean(key, false) else null
		} catch (_: Exception) {
			null
		}
	}

	/** True when the last attempt is younger than [SDK_FEATURES_REFRESH_MS]. A time in the future is not fresh. */
	fun isFresh(account: String?): Boolean {
		if (account.isNullOrEmpty()) return false
		return try {
			val key = attemptKey(account)
			if (!prefs.contains(key)) return false
			val age = clock() - prefs.getLong(key, 0L)
			age in 0 until SDK_FEATURES_REFRESH_MS
		} catch (_: Exception) {
			false
		}
	}

	fun markAttempt(account: String?) {
		if (account.isNullOrEmpty()) return
		prefs.edit { putLong(attemptKey(account), clock()) }
	}

	fun save(account: String?, hasCdp: Boolean) {
		if (account.isNullOrEmpty()) return
		prefs.edit { putBoolean(hasCdpKey(account), hasCdp) }
	}
}
