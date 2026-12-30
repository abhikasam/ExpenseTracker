# Group invitation email setup (Gmail SMTP)

The Android app calls `sendGroupInvitation` in Firebase Functions. SMTP credentials stay in Firebase Secrets and are never stored in the Android app.

1. Sign in to the Firebase CLI on the machine used for deployment:

   ```sh
   npx firebase-tools@latest login
   ```

2. Create a Google App Password for the Gmail account used to send invitations. Google requires 2-Step Verification for App Passwords. Use the 16-character App Password here, not the regular Google account password. [Google App Password instructions](https://support.google.com/mail/answer/185833)

3. Store the sender account and App Password as Firebase secrets. The CLI prompts for each value:

   ```sh
   npx firebase-tools@latest functions:secrets:set SMTP_USER --project expense-tracker-633c1
   npx firebase-tools@latest functions:secrets:set SMTP_PASSWORD --project expense-tracker-633c1
   ```

   `SMTP_USER` should be the Gmail address. `SMTP_PASSWORD` should be its App Password. Do not put either value in source control or chat.

4. Deploy the function:

   ```sh
   npx firebase-tools@latest deploy --only functions --project expense-tracker-633c1
   ```

   Gmail SMTP is preconfigured as `smtp.gmail.com` on port `587` with STARTTLS. During deployment, enter `SMTP_FROM`; use the same Gmail address as `SMTP_USER`, or a sender alias already configured in that Gmail account.

Cloud Functions deployment requires the Firebase project to have billing enabled. After deployment, `Add & invite` sends through Gmail SMTP without opening a mail composer.

## Test invitations locally without Firebase billing

The Android debug build connects to the Functions emulator at `10.0.2.2:5001` and the Auth emulator at `10.0.2.2:9099`. Release builds continue to use Firebase production services. The emulator still sends a real email through Gmail SMTP, so Gmail's sending limits apply.

1. Create `functions/.secret.local` with your local Gmail SMTP credentials:

   ```dotenv
   SMTP_USER=your-sender@gmail.com
   SMTP_PASSWORD=your-16-character-google-app-password
   ```

   Create `functions/.env.local` for the sender address:

   ```dotenv
   SMTP_FROM=your-sender@gmail.com
   ```

   These files are ignored by Git. Keep the App Password out of the Android app, source files, and chat.

2. From the project root, start the emulators:

   ```sh
   npx firebase-tools@latest emulators:start --only auth,functions --project expense-tracker-633c1
   ```

   Open the Emulator Suite UI at `http://localhost:4000`. Create a test email/password user under Authentication, then sign in with that test user in the Android debug app. When the app requests email verification, the Auth emulator prints a local verification link in the terminal; open it, then return to the app and sign in again.

3. Run the app on the Android Studio emulator and use `Add & invite`. The debug app targets the local emulators. A physical Android device needs its own reachable computer IP instead of `10.0.2.2`.

Local emulator accounts are separate from production Firebase accounts. Do not use this debug setup to test production login. The emulator's local credentials only configure local function execution; deploying the function still needs billing enabled.
