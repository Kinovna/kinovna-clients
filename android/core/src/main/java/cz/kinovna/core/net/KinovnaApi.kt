package cz.kinovna.core.net

import cz.kinovna.api.endpoints.AuthApi
import cz.kinovna.api.endpoints.ClientsApi
import cz.kinovna.api.endpoints.EventsApi
import cz.kinovna.api.endpoints.LibraryApi
import cz.kinovna.api.endpoints.ListsApi
import cz.kinovna.api.endpoints.MeApi
import cz.kinovna.api.endpoints.PeopleApi
import cz.kinovna.api.endpoints.PlaybackApi
import cz.kinovna.api.endpoints.SectionsApi
import cz.kinovna.api.endpoints.ProfilesApi
import cz.kinovna.api.endpoints.SetupApi
import cz.kinovna.api.endpoints.SubtitlesApi
import cz.kinovna.api.endpoints.SystemApi
import cz.kinovna.api.endpoints.WatchApi
import cz.kinovna.api.infrastructure.Serializer
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.io.IOException
import cz.kinovna.api.model.RefreshRequest
import cz.kinovna.core.session.Tokens

/** Generated API services over a single Retrofit. */
class KinovnaApi(retrofit: Retrofit) {
    val auth: AuthApi by lazy { retrofit.create(AuthApi::class.java) }
    val me: MeApi by lazy { retrofit.create(MeApi::class.java) }
    val setup: SetupApi by lazy { retrofit.create(SetupApi::class.java) }
    val system: SystemApi by lazy { retrofit.create(SystemApi::class.java) }
    val library: LibraryApi by lazy { retrofit.create(LibraryApi::class.java) }
    val sections: SectionsApi by lazy { retrofit.create(SectionsApi::class.java) }
    val watch: WatchApi by lazy { retrofit.create(WatchApi::class.java) }
    val lists: ListsApi by lazy { retrofit.create(ListsApi::class.java) }
    val playback: PlaybackApi by lazy { retrofit.create(PlaybackApi::class.java) }
    val events: EventsApi by lazy { retrofit.create(EventsApi::class.java) }
    val subtitles: SubtitlesApi by lazy { retrofit.create(SubtitlesApi::class.java) }
    val people: PeopleApi by lazy { retrofit.create(PeopleApi::class.java) }
    val clients: ClientsApi by lazy { retrofit.create(ClientsApi::class.java) }
    val profiles: ProfilesApi by lazy { retrofit.create(ProfilesApi::class.java) }
}

object ApiFactory {
    init {
        // Fields with a null value are not sent: in PATCH a missing field means "no change"
        // and for other requests the server treats a missing Option as null.
        Serializer.kotlinxSerializationJsonConfiguration = { explicitNulls = false }
    }

    val json: kotlinx.serialization.json.Json get() = Serializer.kotlinxSerializationJson

    fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(ScalarsConverterFactory.create())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    /** API over a specific address without login (server verification before saving). */
    fun anonymous(server: HttpUrl, client: OkHttpClient): KinovnaApi =
        KinovnaApi(retrofit(server.toString(), client))

    /**
     * Client with login over [base]. It has its own request queue: the token refresh goes through
     * the anonymous client and must not wait for a free slot in the queue of requests that are themselves waiting
     * for it in [TokenAuthenticator] (after the access token expires everything would hang).
     */
    fun authenticatedClient(
        base: OkHttpClient,
        anonymousApi: KinovnaApi,
        tokens: cz.kinovna.core.session.TokenStore,
        events: cz.kinovna.core.session.SessionEvents,
    ): OkHttpClient = base.newBuilder()
        .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
        .addInterceptor(AuthInterceptor(tokens))
        .authenticator(TokenAuthenticator(tokens, refresher(anonymousApi), events))
        .build()

    private const val MAX_REQUESTS_PER_HOST = 16

    /** Synchronous refresh for [TokenAuthenticator] (client without authentication). */
    fun refresher(anonymousApi: KinovnaApi) = TokenRefresher { refreshToken ->
        val response = try {
            runBlocking { anonymousApi.auth.refresh(RefreshRequest(refreshToken)) }
        } catch (e: IOException) {
            return@TokenRefresher null
        }
        val body = response.bodyOrThrow()
        Tokens(body.accessToken, body.refreshToken, body.deviceId.toString())
    }
}
