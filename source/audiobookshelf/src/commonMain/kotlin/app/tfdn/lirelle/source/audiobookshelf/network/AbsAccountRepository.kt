package app.tfdn.lirelle.source.audiobookshelf.network

import app.tfdn.lirelle.core.network.AccountInfo
import app.tfdn.lirelle.core.network.AccountRepository
import app.tfdn.lirelle.core.network.ApiResult
import app.tfdn.lirelle.core.session.UserProfile
import app.tfdn.lirelle.core.session.profile.ProfileSession
import app.tfdn.lirelle.source.audiobookshelf.network.dto.AbsUserDto

/**
 * An Audiobookshelf profile's account, read with its access token (`GET api/me`): named by its username, its id a
 * UUID, whether it may download from its permissions. `api/me` tells no version. Writes through [session], the
 * profile's own: an answer that comes after the profile closed changes that profile or nothing.
 *
 * Read with the profile's client, whose authorizer renews the token, and marks the profile when the server refuses
 * to renew it.
 */
internal class AbsAccountRepository(
    private val session: ProfileSession,
    private val api: AbsAccountApi,
    private val errors: AbsErrors,
) : AccountRepository {

    override suspend fun account(): ApiResult<AccountInfo> = errors.call(AbsCall.Authenticated) {
        val serverUrl = session.session.value.serverUrl
        val user = api.me(serverUrl).toProfile()
        session.updateUser(user)
        AccountInfo(
            name = user.name,
            username = user.username,
            email = user.email,
            serverUrl = serverUrl,
            serverVersion = null,
        )
    }

    override suspend fun refreshAccount(): ApiResult<Unit> = errors.call(AbsCall.Authenticated) {
        session.updateUser(api.me(session.session.value.serverUrl).toProfile())
    }
}

/**
 * The account as the app keeps it: Audiobookshelf names its accounts by their username, and its id is a UUID. An
 * account may download unless its permissions say it may not.
 */
internal fun AbsUserDto.toProfile() = UserProfile(
    id = id,
    username = username,
    name = username,
    email = null,
    canDownload = permissions?.download != false,
)
