# Nadhim – Firebase database (branch `database`)

This branch replaces the local-only accounts (SharedPreferences) with a real cloud database
using **Firebase Authentication** and **Cloud Firestore**.

## What was added

| Feature | How it works |
|---|---|
| Register / Login | Firebase Authentication (email + password). Passwords are hashed by Firebase and never stored in our code or in Firestore. |
| Fake email protection | After registering, a confirmation link is emailed. The user is signed out and **cannot log in until the link is clicked**. The login screen offers "Resend email". |
| Google sign-in | "Continue with Google" uses Android Credential Manager, then signs in to Firebase with the Google ID token. |
| Forgot password | Sends Firebase's reset-password email to the address typed in the login form. |
| User profile | One Firestore document per user: `users/{uid}` with `name`, `email`, `createdAt`, `lastLoginAt`, `provider`. |
| Tasks | `TaskStore` still saves locally (fast, works offline) and mirrors every add / edit / done / delete to `users/{uid}/tasks/{taskId}`. On login, cloud and local tasks are merged. |

## Files changed

- `ui/auth/RegisterActivity.java` – Firebase sign-up, profile document, verification email.
- `ui/auth/LoginActivity.java` – Firebase login, verified-email check, Google sign-in, password reset.
- `data/TaskStore.java` – same public methods as before, plus Firestore sync (`syncFromCloud`).
- Logout (confirm dialog) – now also calls `FirebaseAuth.getInstance().signOut()`.
- `app/build.gradle` and root `build.gradle` – Firebase and Google sign-in dependencies, `google-services` plugin.
- `app/google-services.json` – Firebase project configuration.
- `AndroidManifest.xml` – `INTERNET` permission.

## Data model (Firestore)

```
users/{uid}
    name, email, createdAt, lastLoginAt, provider
users/{uid}/tasks/{taskId}
    id, title, date, minutes, duration, notes, category, priority, done, updatedAt
```

## Setup from scratch (step by step)

### 1. Get the code

```bash
git fetch origin
git checkout database
```

### 2. Firebase project

1. Open the Firebase console and create a project (or ask the owner to add you as a member).
2. **Add app > Android**, package name `com.example.myapplication`.
3. Download `google-services.json` and put it in the `app/` folder.
4. **Authentication > Sign-in method**: enable **Email/Password** and **Google** (choose a support email).
5. **Firestore Database > Create database**.

### 3. Dependencies (`app/build.gradle`)

```gradle
plugins { id 'com.google.gms.google-services' }

dependencies {
    implementation platform('com.google.firebase:firebase-bom:33.1.2')
    implementation 'com.google.firebase:firebase-auth'
    implementation 'com.google.firebase:firebase-firestore'
    implementation 'androidx.credentials:credentials:1.3.0'
    implementation 'androidx.credentials:credentials-play-services-auth:1.3.0'
    implementation 'com.google.android.libraries.identity.googleid:googleid:1.1.1'
}
```

The root `build.gradle` needs `id 'com.google.gms.google-services' version '4.4.2' apply false`.
Click **Sync Now** afterwards.

### 4. Google sign-in fingerprint (every developer machine)

1. In the Android Studio terminal, run:
   ```bash
   keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```
2. Copy the `SHA1:` value.
3. Firebase console > **Project settings > Your apps > Add fingerprint**, paste it, save.
4. Download `google-services.json` **again** and replace the old one (this generates `default_web_client_id`).

Each teammate has a different debug SHA-1, so each one must add theirs.

### 5. Firestore security rules

Replace the default test-mode rules (they expire and allow everyone in) with:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{uid}/{document=**} {
      allow read, write: if request.auth != null && request.auth.uid == uid;
    }
  }
}
```

### 6. Run and test

1. Run the app on an emulator **with Google Play** (add a Google account in its settings) or on a real phone.
2. Register with a real email. A dialog says a confirmation link was sent.
3. Try to log in **before** clicking the link: it must be refused.
4. Click the link in the email (check spam), then log in: the app opens.
5. Add, complete, edit and delete a task.
6. In the Firebase console check:
   - **Authentication > Users**: the account and its email.
   - **Firestore > users > {uid}**: name, email, `lastLoginAt` (changes at each login).
   - **Firestore > users > {uid} > tasks**: tasks appear, change and disappear with the app.
7. Log out and log in with Google to test the second login method.

## Troubleshooting

| Problem | Fix |
|---|---|
| `cannot find symbol default_web_client_id` | Enable Google sign-in, add the SHA-1, re-download `google-services.json`, sync. |
| Google button: "no credentials available" | Add a Google account to the emulator/phone, use an emulator image with Google Play, update Google Play services. |
| "Requested internal only, but not enough space" | Device Manager > Wipe Data on the emulator (or raise its internal storage). |
| Gradle daemon error mentioning `jdwp` | Run `./gradlew --stop`, remove debug options from `gradle.properties`, use the green Run button, not Debug. |
| Verification email not received | Check spam, tap "Resend email" on the login screen. |

## Known limitations / to do

- Screens that still keep their own local storage (for example older `Calendar`, `AddTask`, `Insights` versions) are **not** synced until they read and write through `TaskStore`.
- Insights numbers must be computed from the saved tasks to be stored/synchronised as real results.
- Do not store passwords in Firestore, ever. Firebase Authentication already protects them.
