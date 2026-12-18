package app.tfdn.lirelle.core.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Puts [agent] on every request, in place of any agent already set (OkHttp's own, Media3's, Coil's): one name for
 * every request the app makes. Installed once, on the public client ([newPublicClient]), which every other client
 * is made from.
 */
class UserAgentInterceptor(private val agent: UserAgent) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response =
        chain.proceed(chain.request().newBuilder().header(UserAgentHeader, agent.value).build())
}
