package com.marfeel.compass.di

import android.annotation.SuppressLint
import android.content.Context
import com.marfeel.compass.cdp.CdpApiClient
import com.marfeel.compass.cdp.CdpManager
import com.marfeel.compass.cdp.MeteredCounter
import com.marfeel.compass.cdp.store.CdpConsentMemoryStore
import com.marfeel.compass.cdp.store.CdpMetersStore
import com.marfeel.compass.cdp.store.CdpSegmentsStore
import com.marfeel.compass.cdp.store.CdpServerPropertiesStore
import com.marfeel.compass.cdp.store.CdpServerSegmentsStore
import com.marfeel.compass.core.ping.IngestPingEmitter
import com.marfeel.compass.core.ping.MultimediaPingEmitter
import com.marfeel.compass.experiences.ContentResolver
import com.marfeel.compass.experiences.ExperiencesApiClient
import com.marfeel.compass.experiences.ExperiencesResponseParser
import com.marfeel.compass.experiences.ExperimentManager
import com.marfeel.compass.experiences.FrequencyCapManager
import com.marfeel.compass.experiences.ReadEditorialsManager
import com.marfeel.compass.experiences.AndroidNetworkInfoProvider
import com.marfeel.compass.experiences.NetworkInfoProvider
import com.marfeel.compass.experiences.RecirculationApiClient
import com.marfeel.compass.features.SDK_FEATURES_TIMEOUT_MS
import com.marfeel.compass.features.SdkFeaturesApiClient
import com.marfeel.compass.features.SdkFeaturesStore
import com.marfeel.compass.newsletter.NEWSLETTER_TIMEOUT_MS
import com.marfeel.compass.newsletter.NewsletterApiClient
import com.marfeel.compass.storage.SessionStorage
import com.marfeel.compass.network.ApiClient
import com.marfeel.compass.storage.Storage
import com.marfeel.compass.tracker.CompassTracker
import com.marfeel.compass.usecase.GetRFV
import com.marfeel.compass.usecase.IngestPing
import com.marfeel.compass.usecase.MultimediaPing
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import okhttp3.Protocol
import com.marfeel.compass.BuildConfig
import java.util.concurrent.TimeUnit

@SuppressLint("StaticFieldLeak")
internal object CompassComponent : CompassServiceLocator {
    internal var context: Context? = null //It'll never leak since the only setter call ensure the context passed is the application one
    override val ingestPingEmitter: IngestPingEmitter by lazy { IngestPingEmitter(getPing()) }
    override val multimediaPingEmitter: MultimediaPingEmitter by lazy { MultimediaPingEmitter(getPingMultimedia()) }
    override val storage: Storage by lazy {
        val context = this.context
        checkNotNull(context)
        Storage(context)
    }
    override val apiClient: ApiClient by lazy {
        ApiClient(
            OkHttpClient.Builder()
                .protocols(listOf(Protocol.HTTP_1_1))
                .addInterceptor { chain ->
                    chain.proceed(
                        chain.request()
                            .newBuilder()
                            .header("User-Agent", getUserAgent())
                            .build()
                    )
                }
                .build()
        )
    }

    private fun getDeviceType(): String {
        val context = this.context

        checkNotNull(context)
        return if (context.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "mobile"
    }

    private fun getUserAgent(): String {
        val deviceType = getDeviceType()

        return "Marfeel-Android-SDK/${BuildConfig.VERSION} (Android) $deviceType"
    }

    override val sessionStorage: SessionStorage by lazy { SessionStorage(storage) }

    override fun getPing(): IngestPing = IngestPing(apiClient, sessionStorage, storage)

    override fun getRFV(): GetRFV = GetRFV(storage, sessionStorage, apiClient)

    override fun getPingMultimedia(): MultimediaPing = MultimediaPing(apiClient, sessionStorage, storage)

    private val experiencesHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request()
                        .newBuilder()
                        .header("User-Agent", getUserAgent())
                        .build()
                )
            }
            .build()
    }
    override val contentResolver: ContentResolver by lazy {
        ContentResolver(experiencesHttpClient)
    }
    override val experiencesResponseParser: ExperiencesResponseParser by lazy {
        ExperiencesResponseParser(contentResolver)
    }
    override val frequencyCapManager: FrequencyCapManager by lazy {
        val context = this.context
        checkNotNull(context)
        FrequencyCapManager(context.getSharedPreferences("CompassExperiencesFreqCaps", Context.MODE_PRIVATE))
    }
    override val readEditorialsManager: ReadEditorialsManager by lazy {
        val context = this.context
        checkNotNull(context)
        ReadEditorialsManager(context.getSharedPreferences("CompassReadEditorials", Context.MODE_PRIVATE))
    }
    override val experimentManager: ExperimentManager by lazy {
        val context = this.context
        checkNotNull(context)
        ExperimentManager(
            preferences = context.getSharedPreferences("CompassExperiments", Context.MODE_PRIVATE),
            userIdProvider = { storage.readOriginalUserId() },
            siteUserIdProvider = { storage.readRegisteredUserId() },
            readUserVars = storage::readUserVars,
            writeUserVar = { name, value -> CompassTracker.writeUserVar(name, value) },
            removeUserVar = { name -> CompassTracker.writeUserVar(name, null) },
        )
    }
    override val networkInfoProvider: NetworkInfoProvider by lazy {
        val context = this.context
        checkNotNull(context)
        AndroidNetworkInfoProvider(context)
    }
    override val recirculationApiClient: RecirculationApiClient by lazy {
        RecirculationApiClient(
            httpClient = experiencesHttpClient,
            storage = storage,
            sessionStorage = sessionStorage
        )
    }
    override val experiencesApiClient: ExperiencesApiClient by lazy {
        ExperiencesApiClient(
            httpClient = experiencesHttpClient,
            storage = storage,
            sessionStorage = sessionStorage,
            experimentManager = experimentManager,
            frequencyCapManager = frequencyCapManager,
            readEditorialsManager = readEditorialsManager,
            networkInfoProvider = networkInfoProvider
        )
    }

    override val cdpApiClient: CdpApiClient by lazy {
        CdpApiClient(httpClient = experiencesHttpClient)
    }

    private val cdpMirrorPrefs by lazy {
        val context = this.context
        checkNotNull(context)
        context.getSharedPreferences("CompassCdpMirror", Context.MODE_PRIVATE)
    }

    override val cdpSegmentsStore: CdpSegmentsStore by lazy { CdpSegmentsStore(cdpMirrorPrefs) }
    override val cdpMetersStore: CdpMetersStore by lazy { CdpMetersStore(cdpMirrorPrefs) }
    override val cdpServerSegmentsStore: CdpServerSegmentsStore by lazy { CdpServerSegmentsStore(cdpMirrorPrefs) }
    override val cdpServerPropertiesStore: CdpServerPropertiesStore by lazy { CdpServerPropertiesStore(cdpMirrorPrefs) }
    override val cdpConsentMemoryStore: CdpConsentMemoryStore by lazy { CdpConsentMemoryStore(cdpMirrorPrefs) }

    override val cdpManager: CdpManager by lazy {
        CdpManager(
            isEnabled = { sessionStorage.readCdpEnabled() },
            api = cdpApiClient,
            accountId = { sessionStorage.readAccountId() },
            getMasterId = storage::readCdpMasterId,
            writeMasterId = { storage.writeCdpMasterId(it) },
            clearMasterId = storage::clearCdpMasterId,
            getUserId = storage::readOriginalUserId,
            getCachedIdentity = storage::readCdpCachedIdentity,
            setCachedIdentity = storage::writeCdpCachedIdentity,
            clearCachedIdentity = storage::clearCdpCachedIdentity,
            getConsent = storage::readUserConsent,
            getSessionId = { sessionStorage.readSession().id },
            segmentsStore = cdpSegmentsStore,
            serverSegmentsStore = cdpServerSegmentsStore,
            serverPropertiesStore = cdpServerPropertiesStore,
            consentMemory = cdpConsentMemoryStore,
            getOwnedSegments = storage::readUserSegments
        ).apply {
            // Reset the meter mirror whenever a write adopts a different master_id
            onMasterIdChanged = { _, _ -> meteredCounter.reset() }
            // A user reset wipes the meters too: the in-memory mirror and the bucket of the previous master
            onIdentityCleared = { account, previousMid ->
                meteredCounter.reset()
                cdpMetersStore.clear(account, previousMid)
            }
        }
    }

    override val meteredCounter: MeteredCounter by lazy {
        MeteredCounter(cdpManager = cdpManager, metersStore = cdpMetersStore, api = cdpApiClient)
    }

    // Shares the pool and the User-Agent of the experiences client, and adds the limit for the whole call.
    override val newsletterApiClient: NewsletterApiClient by lazy {
        NewsletterApiClient(
            httpClient = experiencesHttpClient.newBuilder()
                .callTimeout(NEWSLETTER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build()
        )
    }

    // Same pool and User-Agent as the experiences client, with a limit for the whole call.
    override val sdkFeaturesApiClient: SdkFeaturesApiClient by lazy {
        SdkFeaturesApiClient(
            httpClient = experiencesHttpClient.newBuilder()
                .callTimeout(SDK_FEATURES_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build()
        )
    }

    // Its own file: the setting of the site must stay on disk whatever the reader's consent is.
    override val sdkFeaturesStore: SdkFeaturesStore by lazy {
        val context = this.context
        checkNotNull(context)
        SdkFeaturesStore(context.getSharedPreferences("CompassSdkFeatures", Context.MODE_PRIVATE))
    }
}

internal interface CompassServiceLocator {
    val ingestPingEmitter: IngestPingEmitter
    val multimediaPingEmitter: MultimediaPingEmitter
    val storage: Storage
    val apiClient: ApiClient
    val sessionStorage: SessionStorage
    val contentResolver: ContentResolver
    val experiencesResponseParser: ExperiencesResponseParser
    val frequencyCapManager: FrequencyCapManager
    val readEditorialsManager: ReadEditorialsManager
    val experimentManager: ExperimentManager
    val networkInfoProvider: NetworkInfoProvider
    val recirculationApiClient: RecirculationApiClient
    val experiencesApiClient: ExperiencesApiClient
    val cdpApiClient: CdpApiClient
    val cdpSegmentsStore: CdpSegmentsStore
    val cdpMetersStore: CdpMetersStore
    val cdpServerSegmentsStore: CdpServerSegmentsStore
    val cdpServerPropertiesStore: CdpServerPropertiesStore
    val cdpConsentMemoryStore: CdpConsentMemoryStore
    val cdpManager: CdpManager
    val meteredCounter: MeteredCounter
    val newsletterApiClient: NewsletterApiClient
    val sdkFeaturesApiClient: SdkFeaturesApiClient
    val sdkFeaturesStore: SdkFeaturesStore
    fun getPing(): IngestPing
    fun getRFV(): GetRFV
    fun getPingMultimedia(): MultimediaPing
}
