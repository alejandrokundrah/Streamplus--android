# Appwrite setup for Streamplus

Project ID `6acfa95d003844477577`, endpoint `https://fra.cloud.appwrite.io/v1`.

1. **Auth** → Settings: enable *Email/Password*.
2. **Overview → Add platform**: Android, package name `com.streamplus.app` (add `com.streamplus.app.debug` for debug builds). For iOS add the bundle id.
3. **Databases** → create database with ID `streamplus`.
4. In it create collection with ID `user_data`:
   - Attributes: `userId` (string, size 64, required), `kind` (string, size 64, required), `payload` (string, size 1000000, required).
   - Settings: enable **Document security**. Collection-level permissions: *Users* → Create.
5. (Later, avatars) Storage → bucket ID `avatars`, file security on, Users: Create.

Data model: one document per `<userId>_<kind>` (`profiles`, later `library`, `watched`, ...), readable/writable only by its owner.

## Avatars bucket (profile pictures)
Storage → create bucket ID `avatars`, **enable File security**, Users: *Create*, max file size 5 MB, no extension restriction (or jpg, png, gif, webp). Uploaded avatars are public-read so every device can show them.
