package xyz.nulldev.ts.config

/*
 * Copyright (C) Contributors to the Suwayomi project
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

// Komikku Desktop: simplified, read-only config. Only the AndroidCompat reference config is used;
// app settings are stored separately by the desktop app.

import com.typesafe.config.Config
import com.typesafe.config.ConfigFactory

open class ConfigManager {
    private val generatedModules = mutableMapOf<Class<out ConfigModule>, ConfigModule>()

    val config: Config by lazy { loadConfigs() }

    val loadedModules: Map<Class<out ConfigModule>, ConfigModule>
        get() = generatedModules

    inline fun <reified T : ConfigModule> module(): T = loadedModules[T::class.java] as T

    @Suppress("UNCHECKED_CAST")
    fun <T : ConfigModule> module(type: Class<T>): T = loadedModules[type] as T

    private fun loadConfigs(): Config {
        val compatConfig = ConfigFactory.parseResources("compat-reference.conf")
        val baseConfig =
            ConfigFactory.parseMap(
                mapOf("androidcompat.rootDir" to "$ApplicationRootDir/android-compat"),
            )
        return ConfigFactory
            .empty()
            .withFallback(baseConfig)
            .withFallback(compatConfig)
            .resolve()
    }

    fun registerModule(module: ConfigModule) {
        generatedModules[module.javaClass] = module
    }

    fun registerModules(vararg modules: ConfigModule) {
        modules.forEach { registerModule(it) }
    }
}

object GlobalConfigManager : ConfigManager()
