/**
 * Free automatic invitation mailer for Expense Tracker (no Firebase Blaze plan needed).
 *
 * Setup:
 * 1. Go to https://script.google.com (ideally signed in as tracker4expense@gmail.com)
 *    and open/create your project.
 * 2. Paste this entire file into Code.gs and save.
 * 3. Go to Project Settings (gear icon) -> Script Properties -> Add script properties:
 *      - FIREBASE_WEB_API_KEY: Your Firebase Web API key ("current_key" in app/google-services.json
 *                              or Firebase Console -> Project Settings -> General -> Web API Key).
 *      - FROM_EMAIL (optional): Defaults to "tracker4expense@gmail.com".
 *                               To send from this address when deploying from another Google account,
 *                               add & verify it under Gmail -> Settings -> Accounts and Import -> Send mail as.
 * 4. Click Deploy -> Manage deployments -> Edit (pencil) -> Version: "New version" -> Deploy
 *    (or New deployment -> Web app, Execute as: Me, Who has access: Anyone).
 * 5. Re-authorize Gmail permissions when prompted (uses your Gmail quota, ~100 emails/day free).
 * 6. If you created a new deployment URL, paste it into app/src/main/res/values/strings.xml
 *    as `invite_mailer_url`, then rebuild and install your release APK.
 */

const MAX_INVITES_PER_USER_PER_HOUR = 20;
const DEFAULT_FROM_EMAIL = "tracker4expense@gmail.com";
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function doPost(e) {
  try {
    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const idToken = String(body.idToken || "").trim();
    const to = String(body.to || "").trim().toLowerCase();
    const rawNickname = String(body.nickname || "").trim();
    const nickname = rawNickname || to.split("@")[0];
    const groupName = String(body.groupName || "").trim();

    if (!idToken) {
      return jsonResponse({ ok: false, error: "Missing authentication token." });
    }
    if (!EMAIL_PATTERN.test(to) || to.length > 254) {
      return jsonResponse({ ok: false, error: "Enter a valid recipient email address." });
    }
    if (!nickname || nickname.length > 80) {
      return jsonResponse({ ok: false, error: "Nickname must be 80 characters or fewer." });
    }
    if (!groupName || groupName.length > 120) {
      return jsonResponse({ ok: false, error: "Enter a valid group name." });
    }

    const sender = verifyFirebaseIdToken(idToken);
    if (!sender) {
      return jsonResponse({ ok: false, error: "Invalid or expired Firebase sign-in." });
    }
    if (!sender.emailVerified) {
      return jsonResponse({ ok: false, error: "Verify your email address before inviting people." });
    }

    if (!checkRateLimit(sender.uid)) {
      return jsonResponse({ ok: false, error: "Too many invites sent this hour. Try again later." });
    }

    const inviterEmail = sender.email || "a group member";
    const inviterName = sender.displayName || inviterEmail;
    const subject = `You're invited to join ${groupName}`;
    const textBody =
      `Hello ${nickname},\n\n` +
      `${inviterName} (${inviterEmail}) invited you to join the ${groupName} expense group in Expense Tracker.\n\n` +
      `Sign in to Expense Tracker with this email address (${to}) to get started.`;

    const options = { name: "Expense Tracker" };
    if (sender.email) {
      options.replyTo = sender.email;
    }

    const desiredFrom = (
      PropertiesService.getScriptProperties().getProperty("FROM_EMAIL") || DEFAULT_FROM_EMAIL
    ).trim().toLowerCase();
    const ownerEmail = (Session.getEffectiveUser().getEmail() || "").trim().toLowerCase();
    const aliases = GmailApp.getAliases().map((a) => String(a).trim().toLowerCase());

    if (desiredFrom && desiredFrom !== ownerEmail) {
      if (aliases.indexOf(desiredFrom) !== -1) {
        options.from = desiredFrom;
      } else {
        console.warn(
          `FROM_EMAIL "${desiredFrom}" is not a verified alias for "${ownerEmail}". ` +
          `Add it under Gmail Settings -> Accounts and Import -> Send mail as, ` +
          `or deploy this script directly from "${desiredFrom}".`
        );
      }
    }

    GmailApp.sendEmail(to, subject, textBody, options);

    return jsonResponse({ ok: true });
  } catch (err) {
    console.error("Invite email error:", err);
    return jsonResponse({ ok: false, error: "Couldn't send the invitation email." });
  }
}

function verifyFirebaseIdToken(idToken) {
  const apiKey = PropertiesService.getScriptProperties().getProperty("FIREBASE_WEB_API_KEY");
  if (!apiKey) {
    throw new Error("Missing FIREBASE_WEB_API_KEY script property.");
  }

  const url = `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${encodeURIComponent(apiKey)}`;
  const response = UrlFetchApp.fetch(url, {
    method: "post",
    contentType: "application/json",
    payload: JSON.stringify({ idToken }),
    muteHttpExceptions: true,
  });

  if (response.getResponseCode() !== 200) {
    return null;
  }

  const data = JSON.parse(response.getContentText() || "{}");
  const user = data.users && data.users[0];
  if (!user || !user.localId) {
    return null;
  }

  return {
    uid: String(user.localId),
    email: user.email ? String(user.email) : "",
    displayName: user.displayName ? String(user.displayName) : "",
    emailVerified: user.emailVerified === true,
  };
}

function checkRateLimit(uid) {
  const cache = CacheService.getScriptCache();
  const key = `invite_rate_${uid}`;
  const current = parseInt(cache.get(key) || "0", 10);
  if (current >= MAX_INVITES_PER_USER_PER_HOUR) {
    return false;
  }
  cache.put(key, String(current + 1), 3600);
  return true;
}

function jsonResponse(payload) {
  return ContentService
    .createTextOutput(JSON.stringify(payload))
    .setMimeType(ContentService.MimeType.JSON);
}
