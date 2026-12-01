package cz.kinovna.core.session

/** Permission keys from `GET /me` (`permissions`) that the client uses to hide UI. */
object Permissions {
    const val PLAYBACK_DOWNLOAD = "playback.download"
    const val LISTS_CREATE = "lists.create"
    const val LISTS_SHARE = "lists.share"
    const val DEVICES_PAIR = "devices.pair"
    const val PROFILE_PASSWORD = "profile.password"

    fun pluginUse(pluginId: String) = "plugin.$pluginId.use"
}
