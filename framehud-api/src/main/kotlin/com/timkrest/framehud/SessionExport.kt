// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud

import java.io.File

@ConsistentCopyVisibility
public data class SessionExport private constructor(
    val json: File,
    val html: File,
) {
    public companion object {
        @InternalFrameHudApi
        public fun of(json: File, html: File): SessionExport = SessionExport(json = json, html = html)
    }
}
