package cz.kinovna.player.di

import cz.kinovna.core.playback.CapabilitySource
import cz.kinovna.player.capabilities.DeviceCapabilities
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {
    @Binds
    abstract fun capabilitySource(impl: DeviceCapabilities): CapabilitySource
}
