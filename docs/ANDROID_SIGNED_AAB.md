# Building a signed Android App Bundle

The **Build Signed Android App Bundle** workflow creates a Play-Store-uploadable, signed release AAB. It is started manually from the repository's **Actions** tab.

## One-time signing-key setup

Create an Android upload keystore on a trusted computer. Keep a secure offline backup of the keystore and its passwords; losing the upload key can complicate future app updates.

```bash
keytool -genkeypair -v \
  -keystore share-market-king-upload.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias share-market-king
```

Convert the keystore to a single-line Base64 value. On Linux:

```bash
base64 -w 0 share-market-king-upload.jks
```

On macOS:

```bash
base64 < share-market-king-upload.jks | tr -d '\n'
```

Add the following **repository Actions secrets** under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Complete Base64 output from the command above |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `share-market-king` (or the alias you chose) |
| `ANDROID_KEY_PASSWORD` | Password for that key |

Never commit the keystore, passwords, or Base64 value to Git, and never paste them into an issue or chat.

## Run the build

1. Open the repository's **Actions** tab.
2. Select **Build Signed Android App Bundle**.
3. Select **Run workflow** on the `main` branch.
4. When the run succeeds, open the run's **Artifacts** section and download `share-market-king-signed-aab`.

The artifact contains `app-release.aab`, its SHA-256 checksum, and signature-verification output. The workflow runs the game-engine unit tests before building and verifies the AAB signature before uploading it. Artifacts are retained for 30 days.

## Signing and Play Console

This uses your Android upload key to sign the AAB. If enrolling in Google Play App Signing, Google Play manages the app-signing key and uses this key as the upload key. Keep the same upload key for subsequent updates unless you intentionally rotate it through the Play Console process.
