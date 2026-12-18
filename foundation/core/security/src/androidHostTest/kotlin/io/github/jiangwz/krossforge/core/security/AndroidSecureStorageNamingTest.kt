package io.github.jiangwz.krossforge.core.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 验证 Android 安全存储别名与密文文件名对 service 和 account 的隔离性及定长边界。 */
class AndroidSecureStorageNamingTest {
    @Test
    fun distinctServicesAndDelimiterAmbiguousPairsDoNotCollideWithinLengthBudget() {
        val fileA = androidSecretFileName("io.github.jiangwz.krossforge.alpha.security", "shared-account")
        val fileB = androidSecretFileName("io.github.jiangwz.krossforge.beta.security", "shared-account")
        val aliasA = androidKeystoreAlias("io.github.jiangwz.krossforge.alpha.security", "shared-account")
        val aliasB = androidKeystoreAlias("io.github.jiangwz.krossforge.beta.security", "shared-account")
        assertNotEquals(fileA, fileB)
        assertNotEquals(aliasA, aliasB)

        assertNotEquals(androidSecretFileName("a.b", "c"), androidSecretFileName("a", "b.c"))
        assertNotEquals(androidKeystoreAlias("a.b", "c"), androidKeystoreAlias("a", "b.c"))
        assertNotEquals(androidSecretFileName("a-b", "c"), androidSecretFileName("a", "b-c"))
        assertNotEquals(androidKeystoreAlias("a-b", "c"), androidKeystoreAlias("a", "b-c"))

        val maxId = "a".repeat(128)
        val maxFileName = androidSecretFileName(maxId, maxId)
        assertTrue(maxFileName.length < 100, "最大标识不应导致文件名超长：$maxFileName")
        assertEquals(64, androidSecretDigest("a.b", "c").length)
    }
}
