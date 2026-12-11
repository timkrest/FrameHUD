// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MeasuredScreenTest {

    private val screen = MeasuredScreen()

    @Test
    fun `a screen is named after its activity`() {
        assertEquals("Main", screen.bind("Main"))
        assertEquals("Main", screen.active)
        assertNull(screen.screenOverride)
    }

    @Test
    fun `a rename replaces the active name`() {
        screen.bind("Main")

        val rename = assertIs<MeasuredScreen.Rename.Renamed>(screen.rename("checkout"))

        assertEquals("Main", rename.previous)
        assertEquals("checkout", rename.current)
        assertEquals("checkout", screen.active)
    }

    @Test
    fun `setting the same name changes nothing`() {
        screen.bind("Main")
        screen.rename("checkout")

        assertIs<MeasuredScreen.Rename.None>(screen.rename("checkout"))
        assertEquals("checkout", screen.active)
    }

    @Test
    fun `a name equal to the activity name does not restart the screen`() {
        screen.bind("Main")

        assertIs<MeasuredScreen.Rename.None>(screen.rename("Main"))
        assertEquals("Main", screen.screenOverride)

        assertIs<MeasuredScreen.Rename.None>(screen.rename(null))
        assertEquals("Main", screen.active)
    }

    @Test
    fun `a set name survives a new activity`() {
        screen.bind("Main")
        screen.rename("checkout")
        screen.unbind()

        assertEquals("checkout", screen.bind("Details"))
    }

    @Test
    fun `clearing the name returns to the activity name`() {
        screen.bind("Main")
        screen.rename("checkout")

        val rename = assertIs<MeasuredScreen.Rename.Renamed>(screen.rename(null))

        assertEquals("checkout", rename.previous)
        assertEquals("Main", rename.current)
    }

    @Test
    fun `unbinding returns the last name and clears it`() {
        screen.bind("Main")
        screen.rename("checkout")

        assertEquals("checkout", screen.unbind())
        assertNull(screen.active)
    }

    @Test
    fun `a new fragment renames the screen`() {
        screen.bind("Main")

        val rename = assertIs<MeasuredScreen.Rename.Renamed>(screen.rebind("Cart"))

        assertEquals("Main", rename.previous)
        assertEquals("Cart", rename.current)
        assertEquals("Cart", screen.active)
    }

    @Test
    fun `the same fragment changes nothing`() {
        screen.bind("Cart")

        assertIs<MeasuredScreen.Rename.None>(screen.rebind("Cart"))
        assertEquals("Cart", screen.active)
    }

    @Test
    fun `a set name hides fragment changes until cleared`() {
        screen.bind("Cart")
        screen.rename("checkout")

        assertIs<MeasuredScreen.Rename.None>(screen.rebind("Payment"))
        assertEquals("checkout", screen.active)

        val rename = assertIs<MeasuredScreen.Rename.Renamed>(screen.rename(null))
        assertEquals("checkout", rename.previous)
        assertEquals("Payment", rename.current)
    }

    @Test
    fun `a fragment without a window changes nothing`() {
        assertIs<MeasuredScreen.Rename.None>(screen.rebind("Cart"))

        assertNull(screen.active)
        assertEquals("Main", screen.bind("Main"))
    }

    @Test
    fun `a name set without a window applies to the next screen`() {
        assertIs<MeasuredScreen.Rename.WhileUnbound>(screen.rename("checkout"))

        assertNull(screen.active)
        assertEquals("checkout", screen.bind("Main"))
    }
}
