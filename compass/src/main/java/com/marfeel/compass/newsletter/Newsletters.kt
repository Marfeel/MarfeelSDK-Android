package com.marfeel.compass.newsletter

import com.marfeel.compass.cdp.CdpManager
import com.marfeel.compass.di.CompassComponent
import com.marfeel.compass.newsletter.model.Newsletter
import com.marfeel.compass.newsletter.model.NewsletterConsent
import com.marfeel.compass.newsletter.model.NewsletterException
import com.marfeel.compass.newsletter.model.NewsletterSubscribeResult
import com.marfeel.compass.storage.SessionStorage
import com.marfeel.compass.tracker.CompassTracker
import java.util.TimeZone

/**
 * Public entry point for the newsletters of the site: list them, show a sample edition and subscribe
 * the reader. It is the Android counterpart of the web `newsletter` SDK and gives the same answers.
 *
 * Each call has a limit of 3 seconds and throws a [NewsletterException] when it fails: with the HTTP
 * status when the server answered (400, 403, 404, 429, 503), without it for a timeout, a network error
 * or an SDK that is not initialized. Catch it and keep the screen usable without the newsletter block.
 *
 * The calls suspend and do the network work on `Dispatchers.IO`.
 */
interface Newsletters {
	/**
	 * The newsletters that the site lists on its subscription page.
	 *
	 * Each one has a `state` only when Marfeel knows the reader: the SDK was initialized with
	 * `enableCdp = true`, the reader did not refuse consent, and the first resolve ended.
	 */
	suspend fun getNewsletters(): List<Newsletter>

	/**
	 * The HTML of the latest sent edition of a listed newsletter.
	 * Throws a [NewsletterException] with status 404 when the newsletter is not listed or has no sent edition.
	 */
	suspend fun getSampleEdition(id: String): String

	/**
	 * Subscribes [email] to the newsletters, with the consents that the reader accepted (10 at most).
	 *
	 * The result has one answer for each newsletter. `accepted` does not confirm that the reader is
	 * subscribed: call [getNewsletters] again. Throws a [NewsletterException] with status 429 after
	 * too many attempts.
	 */
	suspend fun subscribe(
		newsletterIds: List<String>,
		email: String,
		consents: List<NewsletterConsent> = emptyList()
	): List<NewsletterSubscribeResult>

	companion object {
		fun getInstance(): Newsletters = NewslettersTracker
	}
}

internal object NewslettersTracker : Newsletters {
	private const val NOT_INITIALIZED_MESSAGE = "not initialized"

	private val apiClient: NewsletterApiClient by lazy { CompassComponent.newsletterApiClient }
	private val cdpManager: CdpManager by lazy { CompassComponent.cdpManager }
	private val sessionStorage: SessionStorage by lazy { CompassComponent.sessionStorage }

	override suspend fun getNewsletters(): List<Newsletter> =
		apiClient.getNewsletters(siteId(), masterId())

	override suspend fun getSampleEdition(id: String): String =
		apiClient.getSampleEdition(siteId(), id)

	override suspend fun subscribe(
		newsletterIds: List<String>,
		email: String,
		consents: List<NewsletterConsent>
	): List<NewsletterSubscribeResult> =
		apiClient.subscribe(
			siteId = siteId(),
			newsletterIds = newsletterIds,
			email = email,
			masterId = masterId(),
			consents = consents,
			// The web sends the page URL: here it is the tracked page, or the URL that trackScreen makes.
			url = sessionStorage.readPage()?.url,
			timezone = TimeZone.getDefault().id
		)

	/** Before `initialize` the service locator has no context and its storage throws: that is also "not initialized". */
	private fun siteId(): Long =
		runCatching { if (CompassTracker.initialized) sessionStorage.readAccountId()?.toLongOrNull() else null }
			.getOrNull()
			?: throw NewsletterException(null, NOT_INITIALIZED_MESSAGE)

	/**
	 * The master id that the SDK has now, never awaited. It is sent only behind the gate of the beacon
	 * (`enableCdp` and consent that is not refused), so an id stored by an earlier run does not leave
	 * the device when the CDP is off.
	 */
	private fun masterId(): String? =
		if (cdpManager.hasConsent()) cdpManager.currentMasterId() else null
}
