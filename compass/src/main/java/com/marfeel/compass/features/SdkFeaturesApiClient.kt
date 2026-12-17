package com.marfeel.compass.features

import com.google.gson.JsonParser
import com.marfeel.compass.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal const val SDK_FEATURES_PATH = "/site/sdk/features"
internal const val SDK_FEATURES_TIMEOUT_MS = 3000L

/** True for a site id that the server accepts: 1 to 10 digits. */
internal fun isSdkFeaturesSiteId(siteId: String?): Boolean =
	siteId != null && siteId.length in 1..10 && siteId.all { it in '0'..'9' }

/** The settings of a site that the SDK reads from the server. */
internal data class SdkFeatures(val hasCdp: Boolean)

/**
 * Reads the settings of a site. Fail-open: any failure (network, a status that is not
 * 2xx, a body that is not a JSON object with a boolean `hasCdp`) gives `null`. Nothing
 * here ever throws.
 */
internal class SdkFeaturesApiClient(
	private val httpClient: OkHttpClient,
	baseUrl: String = BuildConfig.SDK_FEATURES_BASE_URL
) {
	private val baseUrl: String = baseUrl.trimEnd('/')

	/**
	 * Fields that are not known are ignored; a missing or non-boolean `hasCdp` is no answer.
	 * The body is read with the lenient JSON reader of Gson: the only check is on `hasCdp`.
	 */
	suspend fun fetch(siteId: String): SdkFeatures? =
		withContext(Dispatchers.IO) {
			val url = "$baseUrl$SDK_FEATURES_PATH".toHttpUrlOrNull()
				?.newBuilder()
				?.addQueryParameter("siteId", siteId)
				?.build()
				?: return@withContext null

			try {
				httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
					if (!response.isSuccessful) {
						return@withContext null
					}
					val text = response.body?.string() ?: return@withContext null
					val root = JsonParser.parseString(text)

					if (!root.isJsonObject) return@withContext null
					val hasCdp = root.asJsonObject.get("hasCdp")

					if (hasCdp == null || !hasCdp.isJsonPrimitive || !hasCdp.asJsonPrimitive.isBoolean) {
						return@withContext null
					}

					SdkFeatures(hasCdp = hasCdp.asBoolean)
				}
			} catch (_: Exception) {
				null
			}
		}
}
