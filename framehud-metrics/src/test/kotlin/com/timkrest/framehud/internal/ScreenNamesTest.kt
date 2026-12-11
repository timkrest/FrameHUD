// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Activity
import com.timkrest.framehud.FrameHudConfig
import org.junit.Test
import kotlin.test.assertEquals

class ScreenNamesTest {

    private var config = FrameHudConfig()

    private var fragment: String? = "CartFragment"

    private val names = ScreenNames(config = { config }, fragmentOf = { fragment })

    private val activity = CheckoutActivity()

    @Test
    fun `a screen is named after its fragment`() {
        assertEquals("CartFragment", names.of(activity))
    }

    @Test
    fun `without a fragment the activity name is used`() {
        fragment = null

        assertEquals("CheckoutActivity", names.of(activity))
    }

    @Test
    fun `with fragment names off the activity name is used`() {
        config = config.copy(nameScreensByFragment = false)

        assertEquals("CheckoutActivity", names.of(activity))
    }

    @Test
    fun `an invalid fragment name falls back to the activity`() {
        fragment = "q".repeat(MAX_TRACE_NAME_LENGTH + 1)

        assertEquals("CheckoutActivity", names.of(activity))
    }

    private class CheckoutActivity : Activity()
}
