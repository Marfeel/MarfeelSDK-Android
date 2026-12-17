package com.marfeel.compass.features

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class SdkFeaturesApiClientTest {
	private val server = MockWebServer()
	private val httpClient = OkHttpClient()
	private lateinit var apiClient: SdkFeaturesApiClient

	@Before
	fun setUp() {
		apiClient = SdkFeaturesApiClient(httpClient, baseUrl = server.url("/api/").toString())
	}

	@After
	fun tearDown() {
		server.shutdown()
	}

	private fun fetchWithBody(body: String): SdkFeatures? = runBlocking {
		server.enqueue(MockResponse().setBody(body))
		apiClient.fetch("1659")
	}

	private fun fetchWithStatus(code: Int, body: String = """{"hasCdp":true}"""): SdkFeatures? = runBlocking {
		server.enqueue(MockResponse().setResponseCode(code).setBody(body))
		apiClient.fetch("1659")
	}

	@Test
	fun `hasCdp true is read`() {
		assertEquals(SdkFeatures(hasCdp = true), fetchWithBody("""{"hasCdp":true}"""))
	}

	@Test
	fun `hasCdp false is read`() {
		assertEquals(SdkFeatures(hasCdp = false), fetchWithBody("""{"hasCdp":false}"""))
	}

	@Test
	fun `fields that are not known are ignored`() {
		val body = """{"other":{"a":[1,2]},"hasCdp":true,"hasSomethingElse":false}"""

		assertEquals(SdkFeatures(hasCdp = true), fetchWithBody(body))
	}

	@Test
	fun `the request is a GET to the features path with the siteId`() = runBlocking {
		server.enqueue(MockResponse().setBody("""{"hasCdp":true}"""))
		apiClient.fetch("1659")

		val request = server.takeRequest()
		assertEquals("GET", request.method)
		assertEquals("/api/site/sdk/features", request.requestUrl?.encodedPath)
		assertEquals("1659", request.requestUrl?.queryParameter("siteId"))
		assertEquals(1, request.requestUrl?.querySize)
	}

	@Test
	fun `a base url without the last slash gives the same path`() = runBlocking {
		val client = SdkFeaturesApiClient(httpClient, baseUrl = server.url("/api").toString())
		server.enqueue(MockResponse().setBody("""{"hasCdp":true}"""))
		client.fetch("1659")

		assertEquals("/api/site/sdk/features?siteId=1659", server.takeRequest().path)
	}

	@Test
	fun `a missing hasCdp is no answer`() {
		assertNull(fetchWithBody("""{"hasOther":true}"""))
		assertNull(fetchWithBody("{}"))
	}

	@Test
	fun `a hasCdp that is not a boolean is no answer`() {
		assertNull(fetchWithBody("""{"hasCdp":"true"}"""))
		assertNull(fetchWithBody("""{"hasCdp":1}"""))
		assertNull(fetchWithBody("""{"hasCdp":null}"""))
		assertNull(fetchWithBody("""{"hasCdp":{"value":true}}"""))
		assertNull(fetchWithBody("""{"hasCdp":[true]}"""))
	}

	@Test
	fun `a body that is not a JSON object is no answer`() {
		assertNull(fetchWithBody("null"))
		assertNull(fetchWithBody("true"))
		assertNull(fetchWithBody("""[{"hasCdp":true}]"""))
		assertNull(fetchWithBody("<html><body>Service unavailable</body></html>"))
		assertNull(fetchWithBody(""))
		assertNull(fetchWithBody("""{"hasCdp":"""))
	}

	@Test
	fun `a status that is not 2xx is no answer, whatever the body`() {
		assertNull(fetchWithStatus(400))
		assertNull(fetchWithStatus(500))
		assertNull(fetchWithStatus(503))
		assertNull(fetchWithStatus(404, ""))
	}

	@Test
	fun `a connection failure is no answer and does not throw`() = runBlocking {
		server.shutdown()

		assertNull(apiClient.fetch("1659"))
	}

	@Test
	fun `a base url that is not valid is no answer and does not throw`() = runBlocking {
		val client = SdkFeaturesApiClient(httpClient, baseUrl = "not a url")

		assertNull(client.fetch("1659"))
	}

	@Test
	fun `only ids of 1 to 10 digits are site ids that the server accepts`() {
		assertTrue(isSdkFeaturesSiteId("1"))
		assertTrue(isSdkFeaturesSiteId("1659"))
		assertTrue(isSdkFeaturesSiteId("1234567890"))

		assertFalse(isSdkFeaturesSiteId(null))
		assertFalse(isSdkFeaturesSiteId(""))
		assertFalse(isSdkFeaturesSiteId("12345678901"))
		assertFalse(isSdkFeaturesSiteId("acct-id"))
		assertFalse(isSdkFeaturesSiteId("-1"))
		assertFalse(isSdkFeaturesSiteId(" 1659"))
		assertFalse(isSdkFeaturesSiteId("16.59"))
		assertFalse(isSdkFeaturesSiteId("١٢٣"))
	}
}
