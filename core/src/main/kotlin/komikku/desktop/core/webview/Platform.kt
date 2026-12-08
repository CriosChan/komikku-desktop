package komikku.desktop.core.webview

/*
 * Copyright (C) Contributors to the Suwayomi project
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

// Simplified from Suwayomi's Platform helper.

data class PlatformInfo(
    val os: OS,
    val arch: ARCH,
)

object Platform {
    val current: PlatformInfo by lazy {
        PlatformInfo(OS.from(System.getProperty("os.name")), ARCH.from(System.getProperty("os.arch")))
    }
}

enum class OS(
    vararg val aliases: String,
) {
    MACOS("mac", "darwin", "osx"),
    LINUX("linux"),
    WINDOWS("win", "windows"),
    ;

    val isLinux get() = this == LINUX
    val isMacOS get() = this == MACOS
    val isWindows get() = this == WINDOWS

    companion object {
        fun from(name: String): OS = entries.firstOrNull { os -> os.aliases.any { name.startsWith(it, true) } } ?: LINUX
    }
}

enum class ARCH(
    vararg val aliases: String,
) {
    AMD64("amd64", "x86_64", "x64"),
    ARM64("arm64", "aarch64"),
    UNKNOWN,
    ;

    companion object {
        fun from(name: String): ARCH = entries.firstOrNull { a -> a.aliases.any { name.startsWith(it, true) } } ?: UNKNOWN
    }
}
