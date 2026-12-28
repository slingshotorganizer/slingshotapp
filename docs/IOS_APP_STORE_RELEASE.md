# iOS App Store & TestFlight Release Guide (via GitHub Actions)

Because `slingshotorganizer/slingshotapp` is an open-source GitHub repository, **GitHub Actions provides free Apple Silicon (`macos-latest`) runners** with the latest official Xcode preinstalled. You can generate all signing credentials directly from **Linux** (no Apple Silicon Mac needed), store them as encrypted GitHub Repository Secrets, and push signed builds straight to **TestFlight** and the **Apple App Store**.

---

## 1. Prerequisites (Once Your Apple Developer Nonprofit Account Is Approved)

1. Sign in to [Apple Developer Account](https://developer.apple.com/account) and copy your **10-character Team ID** (found under **Membership details**, e.g. `A1B2C3D4E5`).
2. Sign in to [App Store Connect](https://appstoreconnect.apple.com/apps) and click **+** → **New App**:
   - **Platforms:** iOS
   - **Name:** `Slingshot Organizer`
   - **Primary Language:** English (U.S.)
   - **Bundle ID:** Register `com.slingshot.planner.slingshotplanner` (first click *Register a new bundle ID in Certificates, Identifiers & Profiles* — no special capabilities like Push Notifications or Sign in with Apple are needed; `EventKit` calendar access only uses `Info.plist` keys).
   - **SKU:** `slingshot-organizer-ios`

---

## 2. Create Your Apple Distribution Certificate (Directly on Linux!)

Run these commands in a private folder outside the repo (or inside `ios_signing_secrets/`, which is git-ignored):

```bash
mkdir -p ~/slingshot-apple-keys && cd ~/slingshot-apple-keys
chmod 700 ~/slingshot-apple-keys

# 1. Generate a 2048-bit RSA private key and Certificate Signing Request (.csr)
openssl genrsa -out ios_distribution.key 2048
openssl req -new -key ios_distribution.key \
  -out ios_distribution.csr \
  -subj "/emailAddress=slingshotorganizer@gmail.com/CN=Slingshot Collective Distribution/C=US"
```

1. Open [Certificates, Identifiers & Profiles → Certificates](https://developer.apple.com/account/resources/certificates/list) and click **+**.
2. Choose **Apple Distribution** (under *Software*) → Continue → upload `ios_distribution.csr`.
3. Download the issued **`distribution.cer`** into `~/slingshot-apple-keys/`.
4. Convert `distribution.cer` + `ios_distribution.key` into a macOS-compatible `.p12` bundle (note: **`-legacy` is required on OpenSSL 3+** so macOS Keychain can import it!):

```bash
# Convert Apple's DER .cer to PEM, then bundle into a PKCS#12 (.p12) file
openssl x509 -in distribution.cer -inform DER -out distribution.pem -outform PEM

# Choose a strong export password when prompted (save this for IOS_DIST_CERT_PASSWORD)
openssl pkcs12 -export -legacy \
  -inkey ios_distribution.key \
  -in distribution.pem \
  -name "Slingshot Apple Distribution" \
  -out ios_distribution.p12

# Base64-encode the .p12 (single line) for GitHub Secrets:
base64 -w 0 ios_distribution.p12 > ios_distribution.p12.base64
```

---

## 3. Create Your App Store Provisioning Profile

1. Go to [Certificates, Identifiers & Profiles → Profiles](https://developer.apple.com/account/resources/profiles/list) and click **+**.
2. Under **Distribution**, select **App Store Connect** → Continue.
3. Select App ID **`com.slingshot.planner.slingshotplanner`** → Continue.
4. Select the **Apple Distribution** certificate you just created → Continue.
5. Name the profile (e.g., `Slingshot Organizer AppStore`) → **Generate** → Download the `.mobileprovision` file into `~/slingshot-apple-keys/`.
6. Base64-encode it on Linux:

```bash
base64 -w 0 Slingshot_Organizer_AppStore.mobileprovision > profile.mobileprovision.base64
```

---

## 4. Create an App Store Connect API Key (for Headless Uploads Without 2FA Prompts)

1. Open [App Store Connect → Users and Access → Integrations → App Store Connect API](https://appstoreconnect.apple.com/access/integrations/api).
2. Click *Request Access* (if first time), then click **+** under *Team Keys*:
   - **Name:** `GitHub Actions Release`
   - **Access:** `App Manager`
3. Copy your **Issuer ID** (UUID shown at the top of the page) and the new key's **Key ID** (e.g. `2X9R4HXF34`).
4. Download **`AuthKey_<KEY_ID>.p8`** *(Apple only lets you download this file once—back it up safely alongside `ios_distribution.p12`!)*.

---

## 5. Add the 7 Secrets to GitHub

In your GitHub repository, open **Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret Name | Value |
| :--- | :--- |
| `APPLE_TEAM_ID` | Your 10-character Apple Team ID (e.g. `A1B2C3D4E5`) |
| `IOS_DIST_CERT_BASE64` | Contents of `ios_distribution.p12.base64` |
| `IOS_DIST_CERT_PASSWORD` | The password you set when creating `ios_distribution.p12` |
| `IOS_PROVISIONING_PROFILE_BASE64` | Contents of `profile.mobileprovision.base64` |
| `APPSTORE_API_KEY_ID` | The 10-character Key ID from App Store Connect |
| `APPSTORE_API_ISSUER_ID` | The UUID Issuer ID from App Store Connect |
| `APPSTORE_API_PRIVATE_KEY` | Full raw text contents of `AuthKey_<KEY_ID>.p8` (including its `BEGIN` and `END` header/footer lines) |

---

## 6. Triggering a TestFlight / App Store Build

1. On GitHub, open the **Actions** tab → select **iOS App Store Release** in the left sidebar → click **Run workflow**.
2. Keep defaults (`marketing_version: 2.0.0`, `build_number` blank so it auto-increments safely on every upload, `upload_to_app_store: true`) and click **Run workflow**.
3. In ~6–10 minutes:
   - The signed `.ipa` is attached as a downloadable artifact on the GitHub Actions run page.
   - The build is uploaded directly to **App Store Connect → TestFlight**!
   - Once Apple finishes processing (~5–15 minutes), you can test it on physical iPhones/iPads via Apple's free **TestFlight** app, and click **Add for Review** on the **App Store** tab in App Store Connect to publish!
