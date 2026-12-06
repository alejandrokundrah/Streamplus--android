package com.nuvio.app.core.appwrite

/**
 * Connection details of the Streamplus Appwrite project. Neither value is secret: the app only
 * ever holds the signed-in user's own session, never an API key.
 */
internal object AppwriteConfig {
    const val ENDPOINT = "https://fra.cloud.appwrite.io/v1"
    const val PROJECT_ID = "6acfa95d003844477577"

    /** Database and collection that hold every user's synced data. See docs/appwrite-setup.md. */
    const val DATABASE_ID = "streamplus"
    const val USER_DATA_COLLECTION_ID = "user_data"

    /** Platform id registered under Settings > Platforms in the Appwrite console. */
    const val AVATAR_BUCKET_ID = "avatars"
    const val PLATFORM_ID = "com.streamplus.app"
}
