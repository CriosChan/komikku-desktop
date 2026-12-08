package xyz.nulldev.ts.config

/*
 * Copyright (C) Contributors to the Suwayomi project
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

// Komikku Desktop: data lives under the user data dir of "KomikkuDesktop" (XDG on Linux).

import ca.gosyer.appdirs.AppDirs

const val CONFIG_PREFIX = "komikku.desktop"

val ApplicationRootDir: String
    get(): String {
        return System.getProperty(
            "$CONFIG_PREFIX.rootDir",
            AppDirs { appName = "KomikkuDesktop" }.getUserDataDir(),
        )
    }
