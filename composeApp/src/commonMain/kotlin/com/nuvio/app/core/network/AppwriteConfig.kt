package com.nuvio.app.core.network

object AppwriteConfig {
    const val ENDPOINT = "https://fra.cloud.appwrite.io/v1"
    const val PROJECT_ID = "6acfa95d003844477577"
    const val DATABASE_ID = "streamplus"

    const val TABLE_PROFILES = "profiles"
    const val TABLE_PROFILE_SETTINGS = "profile_settings"
    const val TABLE_PROVIDER_CREDENTIALS = "provider_credentials"
    const val TABLE_MEDIA_SERVERS = "media_servers"
    const val TABLE_ADDONS = "addons"
    const val TABLE_PLUGINS = "plugins"
    const val TABLE_LIBRARY_ITEMS = "library_items"
    const val TABLE_WATCH_PROGRESS = "watch_progress"
    const val TABLE_WATCHED_ITEMS = "watched_items"
    const val TABLE_COLLECTIONS = "collections"
    const val TABLE_HOME_CATALOG_SETTINGS = "home_catalog_settings"
    const val TABLE_CALENDAR_SERIES = "calendar_series"
    const val TABLE_DEVICES = "devices"
    const val BUCKET_PROFILE_AVATARS = "6b1581e8001bef51d46d"

    val ALL_USER_TABLES = listOf(
        TABLE_PROFILES,
        TABLE_PROFILE_SETTINGS,
        TABLE_PROVIDER_CREDENTIALS,
        TABLE_MEDIA_SERVERS,
        TABLE_ADDONS,
        TABLE_PLUGINS,
        TABLE_LIBRARY_ITEMS,
        TABLE_WATCH_PROGRESS,
        TABLE_WATCHED_ITEMS,
        TABLE_COLLECTIONS,
        TABLE_HOME_CATALOG_SETTINGS,
        TABLE_CALENDAR_SERIES,
        TABLE_DEVICES,
    )
}
