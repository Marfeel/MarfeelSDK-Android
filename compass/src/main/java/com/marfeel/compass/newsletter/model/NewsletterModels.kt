package com.marfeel.compass.newsletter.model

/**
 * A newsletter that the site lists on its subscription page.
 *
 * [state] is [NewsletterState.SUBSCRIBED] or [NewsletterState.NOT_SUBSCRIBED]. It is null when Marfeel
 * does not know the reader yet: the CDP is off, the reader gave no consent, or the first resolve did not end.
 *
 * [schedule] is the schedule as stored. The hour and minute of each slot are in [timezone] (IANA).
 */
data class Newsletter(
	val id: String,
	val name: String,
	val slug: String? = null,
	val description: String? = null,
	val image: String? = null,
	val tags: List<String> = emptyList(),
	val schedule: Map<String, Any?>? = null,
	val timezone: String? = null,
	val brand: String? = null,
	val category: String? = null,
	val state: String? = null
)

object NewsletterState {
	const val SUBSCRIBED = "subscribed"
	const val NOT_SUBSCRIBED = "not_subscribed"
}

/** A publisher consent that the reader accepted with the subscription. */
data class NewsletterConsent(
	val id: String,
	val versionId: String
)

/**
 * The answer for one newsletter of a subscribe call. [status] is [NewsletterSubscribeStatus.ACCEPTED] or
 * [NewsletterSubscribeStatus.NOT_FOUND]. `accepted` does not confirm that the reader is subscribed:
 * call `getNewsletters()` again to read the state.
 */
data class NewsletterSubscribeResult(
	val id: String,
	val status: String
)

object NewsletterSubscribeStatus {
	const val ACCEPTED = "accepted"
	const val NOT_FOUND = "not_found"
}

/**
 * The failure of a newsletter call.
 *
 * [status] is the HTTP status of the answer (400, 403, 404, 429, 503, ...). It is null when there was no
 * answer: the 3 second timeout (message `timeout`), a network error, or an SDK that is not initialized.
 * The message is the error text of the server, or `HTTP <status>` when the server gave none.
 */
class NewsletterException(val status: Int?, message: String) : Exception(message)
