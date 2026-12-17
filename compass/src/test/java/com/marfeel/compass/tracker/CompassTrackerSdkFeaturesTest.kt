package com.marfeel.compass.tracker

import com.marfeel.compass.cdp.CdpTracker
import com.marfeel.compass.core.model.compass.Session
import com.marfeel.compass.core.model.compass.currentTimeStampInSeconds
import com.marfeel.compass.core.ping.IngestPingEmitter
import com.marfeel.compass.di.CompassComponent
import com.marfeel.compass.features.SDK_FEATURES_REFRESH_MS
import com.marfeel.compass.features.SdkFeatures
import com.marfeel.compass.features.SdkFeaturesApiClient
import com.marfeel.compass.features.SdkFeaturesStore
import com.marfeel.compass.network.ApiClient
import com.marfeel.compass.storage.MockSharedPreference
import com.marfeel.compass.storage.SessionStorage
import com.marfeel.compass.storage.Storage
import com.marfeel.compass.usecase.IngestPing
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** How the stored and the fresh setting of the site drive the CDP flag of the tracker. */
internal class CompassTrackerSdkFeaturesTest {

	private val account = "1659"
	private var now = 1_700_000_000_000L

	private val storage = mockk<Storage>(relaxed = true)
	private val sessionStorage = SessionStorage(storage)
	private val pingEmitter =
		IngestPingEmitter(IngestPing(mockk<ApiClient>(relaxed = true), sessionStorage, storage))
	private val sessionHolder = AtomicReference<Session?>(null)

	private val store = SdkFeaturesStore(MockSharedPreference(), clock = { now })
	private val client = mockk<SdkFeaturesApiClient>()

	@Before
	fun setup() {
		// A live session: the start opens no new one, so each CDP call counted below
		// comes from the setting of the site.
		sessionHolder.set(Session(UUID.randomUUID().toString(), currentTimeStampInSeconds()))
		every { storage.readSession() } answers { sessionHolder.get() }
		every { storage.setSession(any()) } answers { sessionHolder.set(firstArg()) }
		every { storage.readLastPingTimeStamp() } returns currentTimeStampInSeconds()

		mockkObject(CompassComponent)
		every { CompassComponent.storage } returns storage
		every { CompassComponent.sessionStorage } returns sessionStorage
		every { CompassComponent.ingestPingEmitter } returns pingEmitter
		every { CompassComponent.sdkFeaturesStore } returns store
		every { CompassComponent.sdkFeaturesApiClient } returns client

		mockkObject(CdpTracker)
		every { CdpTracker.registerOnIdentityResolved(any(), any(), any(), any()) } just Runs
		every { CdpTracker.onSessionStart() } just Runs
		every { CdpTracker.relinkSiteUserId(any()) } just Runs

		coEvery { client.fetch(any()) } returns null
		CompassTracker.featuresRefreshJob = null
	}

	@After
	fun tearDown() {
		awaitRefresh()
		CompassTracker.featuresRefreshJob = null
		unmockkObject(CdpTracker)
		unmockkObject(CompassComponent)
	}

	/** Waits until the background read of the settings, if one started, has applied its answer. */
	private fun awaitRefresh() = runBlocking {
		withTimeout(5_000) { CompassTracker.featuresRefreshJob?.join() }
	}

	private fun start(accountId: String = account, enableCdp: Boolean = false) {
		CompassTracker.initialize(accountId, 4, enableCdp)
		awaitRefresh()
	}

	private fun resume() {
		pingEmitter.onResumeCallback.invoke()
		awaitRefresh()
	}

	private fun cdpEnabled() = sessionStorage.readCdpEnabled()

	// region the value at the start

	@Test
	fun `a stored true turns the CDP on although enableCdp is false`() {
		store.save(account, true)
		store.markAttempt(account)

		CompassTracker.initialize(account, 4, enableCdp = false)

		assertTrue(cdpEnabled())
		verify(exactly = 1) { CdpTracker.relinkSiteUserId(any()) }
		coVerify(exactly = 0) { client.fetch(any()) }
	}

	@Test
	fun `a stored false keeps the CDP off although enableCdp is true`() {
		store.save(account, false)
		store.markAttempt(account)

		CompassTracker.initialize(account, 4, enableCdp = true)

		assertFalse(cdpEnabled())
		verify(exactly = 0) { CdpTracker.relinkSiteUserId(any()) }
		verify(exactly = 0) { CdpTracker.onSessionStart() }
	}

	@Test
	fun `a stored answer of any age is used at the start`() {
		store.save(account, true)
		store.markAttempt(account)
		now += 100 * SDK_FEATURES_REFRESH_MS

		start(enableCdp = false)

		assertTrue(cdpEnabled())
	}

	@Test
	fun `with nothing stored the CDP flag is the enableCdp argument`() {
		start(enableCdp = true)
		assertTrue(cdpEnabled())
		assertNull(store.read(account))

		start(enableCdp = false)
		assertFalse(cdpEnabled())
	}

	@Test
	fun `with nothing stored the start without enableCdp leaves the CDP off`() {
		CompassTracker.initialize(account, 4)
		awaitRefresh()

		assertFalse(cdpEnabled())
	}

	@Test
	fun `the stored answer of another account is not used`() {
		store.save("42", true)

		start(enableCdp = false)

		assertFalse(cdpEnabled())
	}

	@Test
	fun `the identity hook is registered also with the CDP off`() {
		start(enableCdp = false)

		verify(exactly = 1) { CdpTracker.registerOnIdentityResolved(any(), any(), any(), any()) }
	}

	// endregion

	// region the answer of the server

	@Test
	fun `an answer of true is saved and turns the CDP on in the running session`() {
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)

		start(enableCdp = false)

		assertEquals(true, store.read(account))
		assertTrue(cdpEnabled())
		verify(exactly = 1) { CdpTracker.onSessionStart() }
		verify(exactly = 1) { CdpTracker.relinkSiteUserId(any()) }
		coVerify(exactly = 1) { client.fetch(account) }
	}

	@Test
	fun `an answer of true with the CDP already on starts nothing again`() {
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)

		start(enableCdp = true)

		assertEquals(true, store.read(account))
		assertTrue(cdpEnabled())
		verify(exactly = 0) { CdpTracker.onSessionStart() }
		// Only the link of the start.
		verify(exactly = 1) { CdpTracker.relinkSiteUserId(any()) }
	}

	@Test
	fun `an answer of false with the CDP on is saved and the CDP stays on until the next start`() {
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = false)

		start(enableCdp = true)

		assertEquals(false, store.read(account))
		assertTrue(cdpEnabled())

		// The next start uses the stored answer.
		CompassTracker.initialize(account, 4, enableCdp = true)
		assertFalse(cdpEnabled())
	}

	@Test
	fun `an answer of false with the CDP off is saved and the CDP stays off`() {
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = false)

		start(enableCdp = false)

		assertEquals(false, store.read(account))
		assertFalse(cdpEnabled())
		verify(exactly = 0) { CdpTracker.onSessionStart() }
	}

	@Test
	fun `a stored false changes to on when the server answers true`() {
		store.save(account, false)
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)

		start(enableCdp = false)

		assertEquals(true, store.read(account))
		assertTrue(cdpEnabled())
		verify(exactly = 1) { CdpTracker.onSessionStart() }
	}

	// endregion

	// region failures and the limit of one attempt per refresh time

	@Test
	fun `no answer saves nothing and changes nothing`() {
		start(enableCdp = false)
		assertNull(store.read(account))
		assertFalse(cdpEnabled())

		now += SDK_FEATURES_REFRESH_MS
		start(enableCdp = true)
		assertNull(store.read(account))
		assertTrue(cdpEnabled())

		verify(exactly = 0) { CdpTracker.onSessionStart() }
	}

	@Test
	fun `a failed attempt counts, so a resume inside the refresh time asks nothing`() {
		start(enableCdp = false)
		assertTrue(store.isFresh(account))

		resume()
		now += SDK_FEATURES_REFRESH_MS - 1
		resume()

		coVerify(exactly = 1) { client.fetch(any()) }
	}

	@Test
	fun `a resume after the refresh time asks again and applies the answer`() {
		start(enableCdp = false)
		assertFalse(cdpEnabled())

		now += SDK_FEATURES_REFRESH_MS
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)
		resume()

		coVerify(exactly = 2) { client.fetch(account) }
		assertEquals(true, store.read(account))
		assertTrue(cdpEnabled())
		verify(exactly = 1) { CdpTracker.onSessionStart() }
	}

	@Test
	fun `a second start inside the refresh time asks nothing`() {
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)
		start(enableCdp = false)

		start(enableCdp = false)

		coVerify(exactly = 1) { client.fetch(any()) }
		assertTrue(cdpEnabled())
	}

	@Test
	fun `a request that throws changes nothing and the next one still runs`() {
		coEvery { client.fetch(account) } throws IllegalStateException("boom")

		start(enableCdp = false)

		assertNull(store.read(account))
		assertFalse(cdpEnabled())

		now += SDK_FEATURES_REFRESH_MS
		coEvery { client.fetch(account) } returns SdkFeatures(hasCdp = true)
		resume()

		assertTrue(cdpEnabled())
	}

	@Test
	fun `a store that fails does not break the start`() {
		every { CompassComponent.sdkFeaturesStore } throws IllegalStateException("no context")

		start(enableCdp = true)

		assertTrue(cdpEnabled())
		coVerify(exactly = 0) { client.fetch(any()) }
	}

	@Test
	fun `an account id that is not 1 to 10 digits is never asked for`() {
		listOf("acct-id", "", "12345678901", "16 59").forEach { id ->
			start(accountId = id, enableCdp = true)

			assertNull(CompassTracker.featuresRefreshJob)
			assertFalse(store.isFresh(id))
			assertTrue(cdpEnabled())
		}

		coVerify(exactly = 0) { client.fetch(any()) }
	}

	// endregion
}
