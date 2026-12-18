package komikku.desktop.shell.webview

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

    /** Major version of the Chromium shipped with the JCEF runtime. */
    val chromiumMajor: String = CEFManager.JCEF_VERSION.substringAfter("chromium-").substringBefore('.')

    /**
     * Default User-Agent of the embedded Chromium (reduced UA, as sent by desktop Chrome), so that the WebView
     * needs no override: an overridden UA no longer matches the client hints and Cloudflare rejects the challenge.
     */
    val chromiumUserAgent: String by lazy {
        val system =
            when (current.os) {
                OS.WINDOWS -> "Windows NT 10.0; Win64; x64"
                OS.MACOS -> "Macintosh; Intel Mac OS X 10_15_7"
                OS.LINUX -> "X11; Linux x86_64"
            }
        "Mozilla/5.0 ($system) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromiumMajor.0.0.0 Safari/537.36"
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
