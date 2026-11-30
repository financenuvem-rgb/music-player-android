package com.musicplayer.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FtsQueryTest {
    @Test fun buildsPrefixTerms() {
        assertThat(FtsQuery.build("Águas de Mar")).isEqualTo("aguas* de* mar*")
    }

    @Test fun stripsOperatorsAndQuotes() {
        assertThat(FtsQuery.build("\"rock\" OR -metal* NEAR")).isEqualTo("rock* or* metal* near*")
    }

    @Test fun emptyInputGivesNull() {
        assertThat(FtsQuery.build("  ?!  ")).isNull()
        assertThat(FtsQuery.build(null)).isNull()
    }

    @Test fun limitsTerms() {
        assertThat(FtsQuery.build((1..20).joinToString(" ") { "t$it" })!!.split(' ')).hasSize(8)
    }
}
