package app.tfdn.lirelle.source.komga.network

import app.tfdn.lirelle.core.network.AccountInfo
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.komga.network.dto.UserDto

/**
 * The roles a download needs: the administrator's consent to downloads, and the pages it fetches. Komga has no
 * role hierarchy: `ADMIN` implies neither.
 */
private val DownloadRoles = setOf("FILE_DOWNLOAD", "PAGE_STREAMING")

/**
 * A Komga profile's account, read with its key: named by its email, which is its username and its name. Komga tells
 * its version to administrators only, so none is given. Writes through [session], the profile's own: an answer that
 * comes after the profile closed changes that profile or nothing.
 */
internal class KomgaAccountRepository(
    private val session: ProfileSession,
    private val api: KomgaAccountApi,
    private val errors: KomgaErrors,
) : AccountRepository {

    override suspend fun account(): ApiResult<AccountInfo> = errors.call(KomgaCall.Authenticated) {
        val serverUrl = session.session.value.serverUrl
        val user = api.account(serverUrl).toProfile()
        session.updateUser(user)
        AccountInfo(user.name, user.username, user.email, serverUrl = serverUrl, serverVersion = null)
    }

    override suspend fun refreshAccount(): ApiResult<Unit> = errors.call(KomgaCall.Authenticated) {
        session.updateUser(api.account(session.session.value.serverUrl).toProfile())
    }
}

/** The account as the app keeps it: Komga names its accounts by their email, and gives them no picture. */
internal fun UserDto.toProfile() = UserProfile(
    id = id,
    username = email,
    name = email,
    email = email,
    canDownload = roles.containsAll(DownloadRoles),
    avatarUrl = null,
)
