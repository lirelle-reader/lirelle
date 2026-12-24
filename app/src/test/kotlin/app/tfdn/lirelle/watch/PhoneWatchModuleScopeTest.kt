package app.tfdn.lirelle.watch

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test

class PhoneWatchModuleScopeTest {

    @Test
    fun `cancelling the profile scope cancels the derived watch bridge scope`() {
        val profileScope = CoroutineScope(SupervisorJob())
        val watchScope = PhoneWatchModule.watchBridgeScope(profileScope)

        assertThat(watchScope.isActive).isTrue()
        profileScope.cancel()
        assertThat(watchScope.isActive).isFalse()
    }

    @Test
    fun `uncaught failures in the watch bridge scope route to the profile exception handler`() = runBlocking {
        val caught = CompletableDeferred<Throwable>()
        val handler = CoroutineExceptionHandler { _, failure -> caught.complete(failure) }
        val profileScope = CoroutineScope(SupervisorJob() + handler)
        val watchScope = PhoneWatchModule.watchBridgeScope(profileScope)

        try {
            watchScope.launch { error("teardown failure") }.join()
            assertThat(caught.await().message).isEqualTo("teardown failure")
        } finally {
            profileScope.cancel()
        }
    }
}
