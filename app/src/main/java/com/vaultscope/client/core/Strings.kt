package com.vaultscope.client.core

import androidx.annotation.StringRes
import com.vaultscope.client.R
import com.vaultscope.client.VaultScopeApplication

/**
 * A string resource in the app's current language (`res/values` English, `res/values-de` German).
 * Works outside composition too: in lazy list builders, controllers, models and the background worker.
 * The activity is recreated when the language changes, so screens never keep an old language.
 */
fun tr(@StringRes id: Int): String = VaultScopeApplication.instance.getString(id)

fun tr(@StringRes id: Int, vararg args: Any): String = VaultScopeApplication.instance.getString(id, *args)

/** A page on vaultscope.de, on the German site when the app runs in German. */
fun websiteUrl(path: String = ""): String = tr(R.string.website_url) + path
