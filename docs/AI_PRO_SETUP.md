# AI Pro setup (Firebase AI Logic + credit packs)

Resume Builder offers two ways to use the AI features (Home → ⋮ → **AI settings**):

| Option | Who pays Gemini | What the user does |
|---|---|---|
| **Use my own Gemini key** | The user (free tier at Google AI Studio) | Pastes their key |
| **AI Pro: no key needed** | You, through your Firebase project | Buys a credit pack in the app; 1 AI action = 1 credit |

The code is ready. AI Pro switches on when `app/google-services.json` exists and the credit packs
exist in Google Play. Until then the app builds and runs normally and AI Pro shows
"isn't available in this version of the app yet".

## 1. Firebase project

1. Open <https://console.firebase.google.com> → **Create a project** (for example "Resume Builder").
   Google Analytics is optional.
2. **Add app → Android**, package name **`com.androtask.app`**. Add the SHA-1 of your debug key
   (and later your Play app-signing key). Get it with:
   `keytool -list -v -keystore %USERPROFILE%\.android\debug.keystore -alias androiddebugkey -storepass android`
3. Download **`google-services.json`** and put it in the **`app/`** folder. Rebuild. AI Pro now
   appears as available.

## 2. Firebase AI Logic (Gemini)

1. Console → **AI Logic** → **Get started** → choose **Gemini Developer API**.
   Firebase creates the Gemini key inside your project. It is never put in the app.
2. AI Logic → **Settings** → set a **per-user rate limit**, for example 10 requests per minute,
   so one user can't run up your bill.
3. Free tier limits are small. For real traffic, upgrade the project to the **Blaze** plan and set a
   **budget alert** in Google Cloud billing.
4. The model is set in `app/build.gradle.kts` (`FIREBASE_AI_MODEL`, default `gemini-2.5-flash`).

## 3. App Check (stops other apps from using your Gemini quota)

1. Console → **App Check** → **Apps** → your Android app → **Play Integrity** → add the
   **SHA-256** of your Play **app-signing key** (Play Console → Test and release → App integrity).
2. Debug builds use the debug provider. Run the debug app once, find the Logcat line
   `Enter this debug secret into the allow list…` and add that token under App Check →
   **Manage debug tokens**.
3. When AI Pro works in a debug build and in an internal-testing build, go to App Check → **APIs** →
   **Firebase AI Logic** → **Enforce**.

## 4. Credit packs in Google Play

1. Play Console → create the app, then upload a release (AAB) to **Internal testing**. Billing
   only works for apps installed from Google Play, including internal testing.
2. **Monetize → Products → In-app products** → create two **managed products** with exactly these ids:
   - `credits_50`: 50 credits (for example ₹49)
   - `credits_150`: 150 credits (for example ₹119)
   Set prices and **Activate** them. The ids and credit amounts live in `CreditPack` (`AiCredits.kt`).
3. **Settings → License testing**: add your Gmail account so test purchases aren't charged.
4. Install the app from the internal-testing link, open AI settings → AI Pro → **Buy**.

## How it works

- `AiBackend` (core) is the interface both options implement: `GeminiClient` (own key) and
  `FirebaseAi` (AI Pro).
- `CreditedBackend` checks the balance before each request and takes 1 credit only after Gemini
  answers, so failed requests cost nothing.
- `CreditStore` (Play Billing 8) adds a pack's credits, then consumes the purchase so it can be
  bought again. Each purchase token is counted once, so re-delivered purchases never add credits twice.
- Credits are stored in `ai_credits.xml`, which Android backup includes, so a reinstall keeps them.
  The Gemini key (`ai_settings.xml`) is never backed up.

## Known limits (consider a server later)

The credit balance is kept on the device. App Check blocks modified copies of the app, and the
per-user rate limit caps the damage, but a rooted phone could still edit its own balance. For
stricter control, move the balance to a server: a Cloud Function that verifies purchases with the
Play Developer API, stores credits in Firestore, and calls Gemini itself.
