package com.marfeel.compass.features

import com.marfeel.compass.storage.MockSharedPreference
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import org.junit.Before
import org.junit.Test

class SdkFeaturesStoreTest {
	private var now = 1_700_000_000_000L
	private lateinit var store: SdkFeaturesStore

	@Before
	fun setUp() {
		store = SdkFeaturesStore(MockSharedPreference(), clock = { now })
	}

	@Test
	fun `nothing stored reads null and is not fresh`() {
		assertNull(store.read("1659"))
		assertFalse(store.isFresh("1659"))
	}

	@Test
	fun `save then read gives the saved value`() {
		store.save("1659", true)
		assertEquals(true, store.read("1659"))

		store.save("1659", false)
		assertEquals(false, store.read("1659"))
	}

	@Test
	fun `values are kept per account`() {
		store.save("1", true)
		store.save("2", false)
		store.markAttempt("1")

		assertEquals(true, store.read("1"))
		assertEquals(false, store.read("2"))
		assertNull(store.read("3"))
		assertTrue(store.isFresh("1"))
		assertFalse(store.isFresh("2"))
	}

	@Test
	fun `markAttempt makes the account fresh`() {
		store.markAttempt("1659")

		assertTrue(store.isFresh("1659"))
	}

	@Test
	fun `an attempt is fresh just under the refresh time`() {
		store.markAttempt("1659")
		now += SDK_FEATURES_REFRESH_MS - 1

		assertTrue(store.isFresh("1659"))
	}

	@Test
	fun `an attempt is not fresh at the refresh time and after it`() {
		store.markAttempt("1659")

		now += SDK_FEATURES_REFRESH_MS
		assertFalse(store.isFresh("1659"))

		now += 24 * 60 * 60 * 1000L
		assertFalse(store.isFresh("1659"))
	}

	@Test
	fun `an attempt time in the future is not fresh`() {
		store.markAttempt("1659")
		now -= 1

		assertFalse(store.isFresh("1659"))
	}

	@Test
	fun `a failed attempt keeps the answer unknown`() {
		store.markAttempt("1659")

		assertNull(store.read("1659"))
		assertTrue(store.isFresh("1659"))
	}

	@Test
	fun `an attempt does not change a saved answer`() {
		store.save("1659", true)
		now += SDK_FEATURES_REFRESH_MS
		store.markAttempt("1659")

		assertEquals(true, store.read("1659"))
	}

	@Test
	fun `a saved answer of any age is read`() {
		store.save("1659", false)
		now += 365 * 24 * 60 * 60 * 1000L

		assertEquals(false, store.read("1659"))
	}

	@Test
	fun `a null or empty account stores and reads nothing`() {
		store.save(null, true)
		store.save("", true)
		store.markAttempt(null)
		store.markAttempt("")

		assertNull(store.read(null))
		assertNull(store.read(""))
		assertFalse(store.isFresh(null))
		assertFalse(store.isFresh(""))
	}
}
