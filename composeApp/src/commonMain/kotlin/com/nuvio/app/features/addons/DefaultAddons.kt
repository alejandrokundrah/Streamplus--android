package com.nuvio.app.features.addons

/** Preinstalled on a profile that has never saved an add-on list, in priority order. */
internal val DefaultAddonManifestUrls = listOf(
    "https://v3-cinemeta.strem.io/manifest.json",
    "https://watchhub.strem.io/manifest.json",
    "https://opensubtitles-v3.strem.io/manifest.json",
)

/** A saved list wins even when it is empty, so removed add-ons do not come back. */
internal fun initialAddonUrls(savedUrls: List<String>, hasSavedList: Boolean): List<String> =
    if (hasSavedList) savedUrls else DefaultAddonManifestUrls
