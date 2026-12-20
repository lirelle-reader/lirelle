package app.tfdn.lirelle.core.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.io.IOException as KotlinxIOException
import okio.IOException as OkioIOException
import platform.Foundation.NSError
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorNotConnectedToInternet

class IosTransportFailureTest {

    @Test
    fun recognizesDarwinAndKotlinxIoTransportFailures() {
        val offline = DarwinHttpRequestException(
            NSError.errorWithDomain(NSURLErrorDomain, NSURLErrorNotConnectedToInternet, null),
        )
        assertTrue(offline.isTransportFailure())
        assertTrue(offline.neverReachedServer())
        assertTrue(KotlinxIOException("socket closed").isTransportFailure())
        assertTrue(OkioIOException("eof").isTransportFailure())
        assertTrue(HttpRequestTimeoutException("https://books.example.com", 5_000L).isTransportFailure())
        assertFalse(IllegalStateException("bug").isTransportFailure())
    }
}
