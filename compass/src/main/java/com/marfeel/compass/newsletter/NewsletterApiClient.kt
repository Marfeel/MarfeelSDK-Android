package com.marfeel.compass.newsletter

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.marfeel.compass.BuildConfig
import com.marfeel.compass.newsletter.model.Newsletter
import com.marfeel.compass.newsletter.model.NewsletterConsent
import com.marfeel.compass.newsletter.model.NewsletterException
import com.marfeel.compass.newsletter.model.NewsletterSubscribeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InterruptedIOException

internal const val NEWSLETTER_PATH = "/cdp/newsletter/"
internal const val NEWSLETTER_TIMEOUT_MS = 3000L
internal const val NEWSLETTER_TIMEOUT_MESSAGE = "timeout"

/**
 * Transport for the newsletter endpoints, a port of the web `packages/newsletter/src/client.ts`.
 *
 * Unlike the CDP client, every failure throws a [NewsletterException] with the HTTP status, as the web
 * SDK rejects. The 3 second limit of a call is the `callTimeout` of [httpClient]: the caller gives a
 * client that has it. Optional fields are left out of the body, never sent as null. There is no check
 * of the input: the server does it.
 */
internal class NewsletterApiClient(
	private val httpClient: OkHttpClient,
	baseUrl: String = BuildConfig.CDP_BASE_URL
) {
	private val baseUrl: String = baseUrl.trimEnd('/') + NEWSLETTER_PATH
	private val gson = Gson()
	private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

	suspend fun getNewsletters(siteId: Long, masterId: String?): List<Newsletter> {
		val body = JsonObject().apply {
			addProperty("site_id", siteId)
			masterId?.let { addProperty("master_id", it) }
		}

		return execute(post("newsletters/", body)) { text ->
			array(text, "newsletters").mapNotNull { if (it.isJsonObject) parseNewsletter(it.asJsonObject) else null }
		}
	}

	suspend fun getSampleEdition(siteId: Long, id: String): String {
		val url = "${baseUrl}sample/".toHttpUrlOrNull()
			?.newBuilder()
			?.addQueryParameter("site_id", siteId.toString())
			?.addQueryParameter("newsletter_id", id)
			?.build()
			?: throw NewsletterException(null, "invalid url")

		return execute(Request.Builder().url(url).build()) { it }
	}

	suspend fun subscribe(
		siteId: Long,
		newsletterIds: List<String>,
		email: String,
		masterId: String?,
		consents: List<NewsletterConsent>,
		url: String?,
		timezone: String?
	): List<NewsletterSubscribeResult> {
		val body = JsonObject().apply {
			addProperty("site_id", siteId)
			add("newsletter_ids", JsonArray().apply { newsletterIds.forEach { add(it) } })
			addProperty("email", email)
			masterId?.let { addProperty("master_id", it) }
			if (consents.isNotEmpty()) {
				add("consents", JsonArray().apply {
					consents.forEach { consent ->
						add(JsonObject().apply {
							addProperty("id", consent.id)
							addProperty("version_id", consent.versionId)
						})
					}
				})
			}
			url?.let { addProperty("url", it) }
			timezone?.let { addProperty("timezone", it) }
		}

		return execute(post("subscribe/", body)) { text ->
			array(text, "results").mapNotNull { item ->
				val raw = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
				val id = raw.string("id") ?: return@mapNotNull null

				NewsletterSubscribeResult(id = id, status = raw.string("status") ?: "")
			}
		}
	}

	private fun post(path: String, body: JsonObject): Request =
		Request.Builder()
			.url("$baseUrl$path")
			.post(gson.toJson(body).toRequestBody(jsonMediaType))
			.build()

	/** Runs the call and reads a 2xx body with [read]. Every failure is a [NewsletterException]. */
	private suspend fun <T> execute(request: Request, read: (String) -> T): T =
		withContext(Dispatchers.IO) {
			try {
				httpClient.newCall(request).execute().use { response ->
					val text = response.body?.string() ?: ""

					if (!response.isSuccessful) {
						throw NewsletterException(response.code, errorMessage(text) ?: "HTTP ${response.code}")
					}
					read(text)
				}
			} catch (error: NewsletterException) {
				throw error
			} catch (error: CancellationException) {
				throw error
			} catch (error: InterruptedIOException) {
				// The call timeout and the socket timeouts of OkHttp.
				throw NewsletterException(null, NEWSLETTER_TIMEOUT_MESSAGE)
			} catch (error: Exception) {
				throw NewsletterException(null, error.message ?: error.javaClass.simpleName)
			}
		}

	/** The `error` field of a `{"error": "..."}` body, or null. */
	private fun errorMessage(text: String): String? =
		try {
			JsonParser.parseString(text).takeIf { it.isJsonObject }?.asJsonObject?.string("error")?.takeIf { it.isNotEmpty() }
		} catch (_: Exception) {
			null
		}

	private fun array(text: String, key: String): JsonArray =
		JsonParser.parseString(text).asJsonObject.get(key)?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray()

	private fun parseNewsletter(raw: JsonObject): Newsletter? {
		val id = raw.string("id") ?: return null

		return Newsletter(
			id = id,
			name = raw.string("name") ?: "",
			slug = raw.string("slug"),
			description = raw.string("description"),
			image = raw.string("image"),
			tags = raw.get("tags")?.takeIf { it.isJsonArray }?.asJsonArray
				?.mapNotNull { it.primitiveString() }
				?: emptyList(),
			schedule = raw.get("schedule")?.takeIf { it.isJsonObject }?.let {
				@Suppress("UNCHECKED_CAST")
				gson.fromJson(it, Map::class.java) as? Map<String, Any?>
			},
			timezone = raw.string("timezone"),
			brand = raw.string("brand"),
			category = raw.string("category"),
			state = raw.string("state")
		)
	}

	private fun JsonObject.string(key: String): String? = get(key)?.primitiveString()

	private fun JsonElement.primitiveString(): String? = takeIf { it.isJsonPrimitive }?.asString
}
