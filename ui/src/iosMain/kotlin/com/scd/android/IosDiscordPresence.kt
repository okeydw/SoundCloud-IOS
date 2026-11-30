package com.scd.android

interface IosDiscordTransport {
    fun open(applicationId: String)
    fun login()
    fun tick(): String
    fun send(name: String, details: String, state: String, url: String, artwork: String, startMs: Long, endMs: Long)
    fun clear()
    fun close()
}

object IosDiscordPresence {
    fun install(transport: IosDiscordTransport, supported: Boolean) {
        PresencePublisher.openNative = transport::open
        PresencePublisher.loginNative = transport::login
        PresencePublisher.tickNative = transport::tick
        PresencePublisher.sendNative = { card ->
            transport.send(card.headline, card.details.orEmpty(), card.state.orEmpty(), card.trackUrl.orEmpty(),
                card.artwork.orEmpty(), card.timeline?.startMs ?: 0L, card.timeline?.endMs ?: 0L)
        }
        PresencePublisher.clearNative = transport::clear
        PresencePublisher.stopNative = transport::close
        PresencePublisher.start(supported)
    }
}
