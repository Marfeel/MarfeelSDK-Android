package com.marfeel.compass.experiences

import com.google.gson.JsonObject

/**
 * A test group whose variant comes from a site cookie (croupier `source: COOKIE`, fields
 * `cookieName`, `cookieMapping` and `fallbackVariantId`). On the web the SDK reads the
 * cookie. A native app has no site cookie, so the app reader is always out of the test:
 * no assignment, no `mrfExperiment_<groupId>` user var, nothing served from the group.
 * The fallback variant does not apply either.
 */
internal object CookieGroup {
	private const val SOURCE_COOKIE = "COOKIE"

	fun isCookie(group: JsonObject): Boolean =
		group.get("source")
			?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
			?.asString == SOURCE_COOKIE
}
