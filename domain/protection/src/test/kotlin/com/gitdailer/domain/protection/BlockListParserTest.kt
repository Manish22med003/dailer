package com.gitdailer.domain.protection

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BlockListParserTest {
    @Test fun mixedFormats() {
        val text = """
            # community list
            +91 98765 43210, Loan spam
            "140-123-4567","telemarketing"
            09876543210
            +91 98765 43210
            hello
            12345
        """.trimIndent()
        assertThat(BlockListParser.parse(text)).containsExactly("+919876543210", "1401234567", "09876543210").inOrder()
    }
}
