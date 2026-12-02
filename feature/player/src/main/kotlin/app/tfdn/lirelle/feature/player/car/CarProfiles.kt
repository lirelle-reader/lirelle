package app.tfdn.lirelle.feature.player.car

import android.content.res.Resources
import app.tfdn.lirelle.core.session.Profile
import app.tfdn.lirelle.core.session.ServerKind
import app.tfdn.lirelle.core.ui.nameRes
import app.tfdn.lirelle.feature.player.R

/** What an address starts with before its host: `https://`, in any case. */
private val Scheme = Regex("^[a-z][a-z0-9+.-]*://", RegexOption.IGNORE_CASE)

/**
 * Whether [ServerKind] can hold audiobooks or read-aloud books. Komga and Kavita are ebooks/comics only, so a
 * car never offers switching to them.
 */
internal fun ServerKind.isAudioCapable(): Boolean =
    this == ServerKind.BookOrbit || this == ServerKind.Audiobookshelf

/**
 * The profiles the car lists in its Profiles tab: every audio-capable profile, plus the active profile when it
 * is not audio-capable (so the driver sees what is open and can switch away from it).
 *
 * When fewer than two profiles are listed, the Profiles tab is omitted from the root.
 */
internal fun carProfilesOf(profiles: List<Profile>, currentId: String?): List<CarNode.Profile> {
    val listed = profiles.filter { it.kind.isAudioCapable() || it.id == currentId }
    val duplicates = listed.groupingBy { it.session.user.username to it.kind }
        .eachCount()
        .filterValues { it > 1 }
        .keys
    return listed.map { profile ->
        val key = profile.session.user.username to profile.kind
        CarNode.Profile(
            id = profile.id,
            username = profile.session.user.username,
            kind = profile.kind,
            serverHost = if (key in duplicates) serverHostOf(profile.session.serverUrl) else null,
            current = profile.id == currentId,
            signInNeeded = profile.signInNeeded,
        )
    }
}

/** The line under a profile's username in the Profiles tab. */
internal fun profileSubtitle(resources: Resources, profile: CarNode.Profile): String {
    val kindName = resources.getString(profile.kind.nameRes)
    val source = profile.serverHost?.let { "$kindName · $it" } ?: kindName
    return when {
        profile.current -> resources.getString(R.string.car_profile_active, source)
        profile.signInNeeded -> resources.getString(R.string.car_profile_sign_in, source)
        else -> source
    }
}

/** [address] without its scheme or trailing slash, for disambiguating two accounts on different servers. */
private fun serverHostOf(address: String): String = address.trim().replace(Scheme, "").trimEnd('/')

/**
 * What the car's service-level browser asks about the device's profiles: which profiles to list, and switching
 * to another profile.
 */
interface CarProfileSwitcher {
    /** The profiles to list in the Profiles tab; fewer than 2 hides the tab from the root. */
    fun profiles(): List<CarNode.Profile>

    /** The id of the profile currently active in the service, or null during a switch. */
    fun activeProfileId(): String?

    /**
     * Switches the device to [profileId] and waits until the service has activated it.
     *
     * @return true when [profileId] is now active in the service; false when the profile is gone or could not
     *   be activated.
     */
    suspend fun switchTo(profileId: String): Boolean
}
