# Newsletter module — internal reference

Reference for `compass/src/main/java/com/marfeel/compass/newsletter/`. It is a port of the web SDK
`MarfeelSDK/packages/newsletter/src/client.ts`. When the two disagree, the web is the source of truth unless a
native deviation is listed below. The iOS SDK has the same module (`CompassSDK/Newsletter/`): keep the names and
the shapes equal.

## Layers

| Layer | File | Role |
|---|---|---|
| Public facade | `Newsletters.kt` (`Newsletters` interface, `NewslettersTracker` object) | Reads the site id, the master id, the page and the timezone; calls the transport |
| Transport | `NewsletterApiClient.kt` | One method per endpoint. Every failure throws `NewsletterException` |
| Models | `model/NewsletterModels.kt` | `Newsletter`, `NewsletterConsent`, `NewsletterSubscribeResult`, `NewsletterException` |
| Wiring | `di/di.kt` | `newsletterApiClient`: the experiences HTTP client with `callTimeout` of 3 s |

## Endpoints

Base URL: `BuildConfig.CDP_BASE_URL` + `/cdp/newsletter/`. No cookies. The trailing slashes are part of the contract.

| Call | Request | Answer |
|---|---|---|
| `getNewsletters()` | `POST newsletters/` `{site_id, master_id?}` | `{newsletters: [...]}` |
| `getSampleEdition(id)` | `GET sample/?site_id=&newsletter_id=` | HTML text |
| `subscribe(ids, email, consents)` | `POST subscribe/` `{site_id, newsletter_ids, email, master_id?, consents?: [{id, version_id}], url?, timezone?}` | `{results: [{id, status}]}` |

- `site_id` is a JSON number. A field without a value is left out, never sent as `null`. `consents` is left out when empty.
- There is no check of the input in the client. The server checks it (400).
- `state` and `status` stay strings (`NewsletterState`, `NewsletterSubscribeStatus` have the known values), so a
  new server value does not break the parse.

## Errors

Every failure is a `NewsletterException(status, message)`, as the web SDK rejects.

| Case | `status` | `message` |
|---|---|---|
| The server answered with an error (400, 403, 404, 429, 503, ...) | the HTTP status | the `error` field of the body, else `HTTP <status>` |
| No answer in 3 s (the whole call, body included) | `null` | `timeout` |
| Network error | `null` | the message of the cause (the exception is the `cause`) |
| A 2xx body that does not parse | `null` | `invalid response` |
| `CompassTracking.initialize` was not called | `null` | `not initialized` |

This is the only module of the SDK that does not fail open: the app must tell a 404 (no sample) from a 429
(too many attempts). A `CancellationException` is not wrapped.

## Native deviations

- **`master_id` gate.** The web sends the master id whenever compass has one. Here it is sent only when
  `CdpManager.hasConsent()` is true (the CDP is on, which the setting of the site decides, and CMP consent is not refused), the gate of the beacon.
  It is never awaited. The id is stored across runs, so a returning reader has it at once; on a new install the field is left out until a resolve ends, and `getNewsletters()` gives no `state`.
- **`url`.** The web sends `window.location.href`. Here it is `sessionStorage.readPage()?.url`: the URL of
  `trackNewPage`, or the synthetic URL that `trackScreen` makes. It is left out when no page is tracked.
- **Base URL.** The web hard-codes the host. Here it is `CDP_BASE_URL` (the same host), which tests can replace.

## Not in the SDK

Unsubscribe, and the subscription of members-only newsletters, go from the server of the publisher through the
headless API (`/cdp/newsletter/headless/subscribe/` and `/unsubscribe/`) with the API key of the site.
