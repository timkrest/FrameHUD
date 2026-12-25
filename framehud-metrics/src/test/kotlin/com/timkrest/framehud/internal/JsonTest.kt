// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals

class JsonTest {

    @Test
    fun `strings escape quotes, backslashes and control characters`() {
        val json = buildJsonObject { put("text", "a\"b\\c\nd\u0001") }

        assertEquals("""{"text":"a\"b\\c\nd\u0001"}""", json)
    }

    @Test
    fun `nulls and non-finite floats are written as null`() {
        val json = buildJsonObject {
            put("missing", null as String?)
            put("nan", Float.NaN)
            put("infinity", Float.POSITIVE_INFINITY)
        }

        assertEquals("""{"missing":null,"nan":null,"infinity":null}""", json)
    }
}
