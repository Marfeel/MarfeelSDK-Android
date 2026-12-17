package com.marfeel.demoapp

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marfeel.compass.cdp.Cdp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

private const val SDK_FEATURES_URL = "https://api.newsroom.bi/api/site/sdk/features?siteId="
private const val CDP_STATE_POLLS = 20

/**
 * Shows the setting of the site as the server answers it, and the CDP state as an app
 * can see it. The SDK reads the same endpoint itself; this request is only for the screen.
 */
@Composable
fun SdkFeaturesSection(accountId: String) {
	var answer by remember { mutableStateOf("Loading…") }
	var cdpState by remember { mutableStateOf(readCdpState()) }

	LaunchedEffect(accountId) {
		answer = withContext(Dispatchers.IO) { fetchSdkFeatures(accountId) }
		Log.d("Compass", "SDK features of $accountId: $answer")
	}
	// The SDK turns the CDP on in the background after its own request: watch it for a while.
	LaunchedEffect(Unit) {
		repeat(CDP_STATE_POLLS) {
			cdpState = readCdpState()
			delay(1000)
		}
	}

	Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
		Text(
			text = "SDK features (site $accountId)",
			color = Color.Black,
			style = TextStyle.Default.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
			modifier = Modifier.padding(bottom = 4.dp)
		)
		Text(
			text = "GET $SDK_FEATURES_URL$accountId",
			color = Color.Gray,
			style = TextStyle.Default.copy(fontSize = 11.sp)
		)
		Text(
			text = answer,
			color = Color.Black,
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 8.dp)
				.clip(RoundedCornerShape(4.dp))
				.background(Color(0xFFF0F0F0))
				.padding(12.dp),
			style = TextStyle.Default.copy(fontSize = 12.sp, fontFamily = FontFamily.Monospace)
		)
		Text(
			text = "CDP in the SDK: $cdpState",
			color = Color.Black,
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 8.dp)
				.clip(RoundedCornerShape(4.dp))
				.background(Color(0xFFF0F0F0))
				.padding(12.dp),
			style = TextStyle.Default.copy(fontSize = 12.sp)
		)
		OutlinedButton(
			modifier = Modifier.padding(top = 8.dp),
			onClick = { cdpState = readCdpState() }
		) {
			Text(text = "Refresh CDP state", style = TextStyle.Default.copy(fontSize = 12.sp))
		}
	}
}

/** The profile is empty while the CDP is off, so a master_id shows that it is on. */
private fun readCdpState(): String =
	try {
		val profile = Cdp.getInstance().getUserProfile()
		val masterId = profile.masterId
		if (masterId == null) {
			"off, or on with no master_id yet"
		} else {
			"on\nmaster_id: $masterId\nresolved in this run: ${profile.identityFresh}"
		}
	} catch (error: Exception) {
		"not available (${error.javaClass.simpleName})"
	}

/** The status and the raw body of the answer, or a text that says why there is none. */
private fun fetchSdkFeatures(accountId: String): String {
	var connection: HttpURLConnection? = null
	return try {
		connection = URL("$SDK_FEATURES_URL$accountId").openConnection() as HttpURLConnection
		connection.connectTimeout = 5000
		connection.readTimeout = 5000
		val status = connection.responseCode
		val stream = if (status in 200..299) connection.inputStream else connection.errorStream
		val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
		if (status in 200..299) body else "Request failed: HTTP $status\n$body"
	} catch (error: Exception) {
		"Request failed: ${error.javaClass.simpleName}: ${error.message}"
	} finally {
		connection?.disconnect()
	}
}
