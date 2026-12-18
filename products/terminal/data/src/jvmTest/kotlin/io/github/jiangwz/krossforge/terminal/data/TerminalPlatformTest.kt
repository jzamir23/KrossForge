package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.TerminalCredentialStore
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class TerminalPlatformTest {
    @Test
    fun isolatedContainerResolvesAndClosesTheSamePlatformServices() = runTest {
        val file = Files.createTempFile("krossforge-terminal", ".db")
        try {
            val platform = createTerminalDataPlatform(file)
            val app = koinApplication { modules(terminalDataModule(platform)) }
            try {
                assertSame(platform.repository, app.koin.get<TerminalRepository>())
                assertSame(platform.repository, app.koin.get<TerminalCredentialStore>())
                assertSame(platform.hostNetworkObserver, app.koin.get<HostNetworkObserver>())
                assertEquals(emptyList(), platform.repository.endpoints().first())
            } finally {
                app.close()
            }
            assertFailsWith<IllegalStateException> { platform.repository.credentialState("closed") }
            assertFailsWith<IllegalStateException> { platform.repository.probe("closed") }
            platform.close()
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
