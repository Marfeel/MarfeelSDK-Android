package com.marfeel.compass.newsletter.model

/**
 * A newsletter that the site lists on its subscription page.
 *
 * [state] is [NewsletterState.SUBSCRIBED] or [NewsletterState.NOT_SUBSCRIBED]. It is null when the SDK
 * has no master id for the reader yet: the CDP is off, the reader refused consent, or no resolve ended.
 *
 * [subscribersOnly] is display data only: Marfeel does not restrict who subscribes, so the app (or the
 * server of the publisher) decides whom its form lets subscribe.
 *
 * [schedule] is the schedule as stored. The hour and minute of each slot are in [timezone] (IANA).
 * Its values are `String`, `Boolean`, `Int` (`Long` when the number does not fit, `Double` when it has
 * decimals), `List<Any?>` and `Map<String, Any?>`.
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
	val subscribersOnly: Boolean = false,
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
 * answer: the 3 second timeout (message `timeout`), a network error (its exception is the [cause]), an
 * answer that cannot be read (message `invalid response`), or an SDK that is not initialized.
 * The message is the error text of the server, or `HTTP <status>` when the server gave none.
 */
class NewsletterException(val status: Int?, message: String, cause: Throwable? = null) : Exception(message, cause)
