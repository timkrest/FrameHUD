// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

internal fun threadsNamed(name: String): Int = Thread.getAllStackTraces().keys.count { it.name == name }
