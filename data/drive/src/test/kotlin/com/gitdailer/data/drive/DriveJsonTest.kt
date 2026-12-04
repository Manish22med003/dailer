package com.gitdailer.data.drive

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DriveJsonTest {
    @Test fun parsesListReply() {
        val json = """{"files":[{"id":"1AbC_d","modifiedTime":"2026-12-04T10:15:30.000Z"}]}"""
        assertThat(DriveJson.firstId(json)).isEqualTo("1AbC_d")
        assertThat(DriveJson.modifiedTime(json)).isEqualTo(java.time.Instant.parse("2026-12-04T10:15:30Z").toEpochMilli())
    }

    @Test fun emptyList() {
        assertThat(DriveJson.firstId("""{"files":[]}""")).isNull()
        assertThat(DriveJson.modifiedTime("""{"files":[]}""")).isNull()
    }

    @Test fun escapesNames() {
        assertThat(DriveJson.quote("a\"b")).isEqualTo("\"a\\\"b\"")
        assertThat(DriveJson.queryLiteral("Asha's.vcf")).isEqualTo("'Asha\\'s.vcf'")
    }
}
