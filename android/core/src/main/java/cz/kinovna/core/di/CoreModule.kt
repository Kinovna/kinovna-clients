package cz.kinovna.core.di

import android.content.Context
import cz.kinovna.core.device.ClientInfo
import cz.kinovna.core.net.ApiFactory
import cz.kinovna.core.net.AuthInterceptor
import cz.kinovna.core.net.BaseUrlInterceptor
import cz.kinovna.core.net.KinovnaApi
import cz.kinovna.core.net.TokenAuthenticator
import cz.kinovna.core.session.EncryptedTokenStore
import cz.kinovna.core.session.SessionEvents
import cz.kinovna.core.session.SettingsStore
import cz.kinovna.core.session.TokenStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Client without a token (server verification, refresh). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Anonymous

/** Scope for the whole lifetime of the app. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun tokenStore(@ApplicationContext context: Context): TokenStore = EncryptedTokenStore(context)

    @Provides
    @Singleton
    fun settingsStore(@ApplicationContext context: Context): SettingsStore = SettingsStore(context)

    @Provides
    @Singleton
    fun sessionEvents(): SessionEvents = SessionEvents()

    @Provides
    @Singleton
    fun contentChanges(): cz.kinovna.core.content.ContentChanges = cz.kinovna.core.content.ContentChanges()

    /** Base of all clients: timeouts, User-Agent, substitution of the server address. */
    @Provides
    @Singleton
    @Anonymous
    fun anonymousClient(settings: SettingsStore, client: ClientInfo): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", client.userAgent).build())
            }
            .addInterceptor(BaseUrlInterceptor { settings.server })
            .build()

    @Provides
    @Singleton
    @Anonymous
    fun anonymousApi(@Anonymous client: OkHttpClient): KinovnaApi =
        KinovnaApi(ApiFactory.retrofit(BaseUrlInterceptor.PLACEHOLDER, client))

    @Provides
    @Singleton
    fun authenticatedClient(
        @Anonymous base: OkHttpClient,
        @Anonymous anonymousApi: KinovnaApi,
        tokens: TokenStore,
        events: SessionEvents,
    ): OkHttpClient =
        ApiFactory.authenticatedClient(base, anonymousApi, tokens, events)

    @Provides
    @Singleton
    fun api(client: OkHttpClient): KinovnaApi = KinovnaApi(ApiFactory.retrofit(BaseUrlInterceptor.PLACEHOLDER, client))
}
