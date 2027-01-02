/**
 * 6-digit Email OTP authentication backend for Expense Tracker (Google Apps Script + Brevo HTTP API).
 * Stays on the free Firebase Spark plan (no Blaze plan / Cloud Functions needed).
 *
 * Setup:
 * 1. Go to https://script.google.com and create a NEW project (e.g., "ExpenseTrackerEmailOtp").
 *    Keep this separate from InviteMailer.gs.
 * 2. Paste this entire file into Code.gs and save.
 * 3. In Brevo (https://app.brevo.com):
 *      - Senders & IP -> Senders: verify your sender email (e.g. tracker4expense@gmail.com or your domain).
 *      - SMTP & API -> API Keys: create a transactional API key ("xkeysib-...").
 *        (Apps Script uses HTTPS, so it calls Brevo's HTTP API instead of raw TCP SMTP.)
 * 4. In Firebase Console -> Project Settings -> Service accounts -> Generate new private key.
 *    Open the downloaded JSON file (NEVER commit it to Git!) and copy:
 *      - project_id
 *      - client_email
 *      - private_key
 * 5. In Apps Script -> Project Settings (gear icon) -> Script Properties, add:
 *      - BREVO_API_KEY          : xkeysib-...
 *      - BREVO_SENDER_EMAIL     : your verified Brevo sender email
 *      - BREVO_SENDER_NAME      : Expense Tracker (optional)
 *      - FIREBASE_PROJECT_ID    : expense-tracker-633c1
 *      - FIREBASE_CLIENT_EMAIL  : service-account client_email
 *      - FIREBASE_PRIVATE_KEY   : service-account private_key (paste full PEM including BEGIN/END lines)
 * 6. Click Deploy -> New deployment -> Web app:
 *      - Execute as: Me
 *      - Who has access: Anyone
 * 7. Copy the deployed Web App URL (https://script.google.com/macros/s/.../exec)
 *    and paste it into app/src/main/res/values/strings.xml as `email_otp_url`.
 * 8. Rebuild and install your APK.
 */

const OTP_TTL_SECONDS = 600; // 10 minutes
const OTP_RESEND_COOLDOWN_SECONDS = 60;
const MAX_OTP_SENDS_PER_HOUR = 5;
const MAX_OTP_ATTEMPTS = 5;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function doPost(e) {
  try {
    const body = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    const action = String(body.action || "").trim().toLowerCase();

    if (action === "send_push") {
      return handleSendPush(body);
    }

    const email = String(body.email || "").trim().toLowerCase();

    if (!EMAIL_PATTERN.test(email) || email.length > 254) {
      return jsonResponse({ ok: false, error: "Enter a valid email address." });
    }

    if (action === "send_otp") {
      return handleSendOtp(email);
    }
    if (action === "verify_otp") {
      const otp = String(body.otp || "").trim();
      return handleVerifyOtp(email, otp);
    }
    return jsonResponse({ ok: false, error: "Unsupported action." });
  } catch (err) {
    console.error("EmailOtpAuth error:", err);
    return jsonResponse({ ok: false, error: "Authentication service error. Please try again." });
  }
}

function handleSendOtp(email) {
  const cache = CacheService.getScriptCache();
  const cooldownKey = `otp_cd_${hashHex(email).slice(0, 32)}`;
  if (cache.get(cooldownKey)) {
    return jsonResponse({ ok: false, error: "Please wait a minute before requesting another code." });
  }

  const hourlyKey = `otp_hr_${hashHex(email).slice(0, 32)}`;
  const sentThisHour = parseInt(cache.get(hourlyKey) || "0", 10);
  if (sentThisHour >= MAX_OTP_SENDS_PER_HOUR) {
    return jsonResponse({ ok: false, error: "Too many codes requested this hour. Try again later." });
  }

  const otp = generateSixDigitOtp();
  const salt = Utilities.getUuid();
  const otpHash = hashHex(`${salt}:${email}:${otp}`);
  const otpKey = `otp_code_${hashHex(email).slice(0, 32)}`;

  sendOtpViaBrevo(email, otp);

  cache.put(
    otpKey,
    JSON.stringify({ salt, hash: otpHash, attempts: 0 }),
    OTP_TTL_SECONDS
  );
  cache.put(cooldownKey, "1", OTP_RESEND_COOLDOWN_SECONDS);
  cache.put(hourlyKey, String(sentThisHour + 1), 3600);

  return jsonResponse({ ok: true, cooldownSeconds: OTP_RESEND_COOLDOWN_SECONDS });
}

function handleVerifyOtp(email, otp) {
  if (!/^\d{6}$/.test(otp)) {
    return jsonResponse({ ok: false, error: "Enter the 6-digit code from your email." });
  }

  const cache = CacheService.getScriptCache();
  const otpKey = `otp_code_${hashHex(email).slice(0, 32)}`;
  const raw = cache.get(otpKey);
  if (!raw) {
    return jsonResponse({ ok: false, error: "Code expired or not found. Request a new code." });
  }

  const record = JSON.parse(raw);
  if (record.attempts >= MAX_OTP_ATTEMPTS) {
    cache.remove(otpKey);
    return jsonResponse({ ok: false, error: "Too many wrong attempts. Request a new code." });
  }

  const expectedHash = String(record.hash || "");
  const providedHash = hashHex(`${record.salt}:${email}:${otp}`);
  if (!constantTimeEquals(expectedHash, providedHash)) {
    record.attempts = (record.attempts || 0) + 1;
    if (record.attempts >= MAX_OTP_ATTEMPTS) {
      cache.remove(otpKey);
      return jsonResponse({ ok: false, error: "Too many wrong attempts. Request a new code." });
    }
    cache.put(otpKey, JSON.stringify(record), OTP_TTL_SECONDS);
    const remaining = MAX_OTP_ATTEMPTS - record.attempts;
    return jsonResponse({
      ok: false,
      error: `Incorrect code. ${remaining} ${remaining === 1 ? "attempt" : "attempts"} left.`,
    });
  }

  // Single-use code: remove immediately after successful match.
  cache.remove(otpKey);

  const uid = getOrCreateVerifiedFirebaseUser(email);
  const customToken = createFirebaseCustomToken(uid);
  return jsonResponse({ ok: true, customToken, email });
}

function sendOtpViaBrevo(toEmail, otp) {
  const props = PropertiesService.getScriptProperties();
  const apiKey = (props.getProperty("BREVO_API_KEY") || "").trim();
  const senderEmail = (props.getProperty("BREVO_SENDER_EMAIL") || "").trim();
  const senderName = (props.getProperty("BREVO_SENDER_NAME") || "Expense Tracker").trim();

  if (!apiKey || !senderEmail) {
    throw new Error("Missing BREVO_API_KEY or BREVO_SENDER_EMAIL script property.");
  }

  const subject = `${otp} is your Expense Tracker sign-in code`;
  const textContent =
    `Your Expense Tracker sign-in code is: ${otp}\n\n` +
    `This code expires in 10 minutes. If you didn't request this, you can safely ignore this email.`;
  const htmlContent =
    `<div style="font-family:Arial,sans-serif;max-width:460px;margin:0 auto;padding:24px;border:1px solid #e5ebe7;border-radius:14px;">` +
    `<p style="font-size:12px;letter-spacing:1.2px;color:#6f7e78;font-weight:bold;margin:0 0 8px;">EXPENSE TRACKER</p>` +
    `<h2 style="color:#202f2b;margin:0 0 12px;">Your sign-in code</h2>` +
    `<div style="font-size:32px;letter-spacing:8px;font-weight:bold;color:#285c49;background:#e7f0ea;padding:16px;text-align:center;border-radius:12px;margin:16px 0;">${otp}</div>` +
    `<p style="color:#6f7e78;font-size:13px;line-height:1.5;margin:12px 0 0;">This code expires in 10 minutes. If you didn't request this code, you can safely ignore this email.</p>` +
    `</div>`;

  const response = UrlFetchApp.fetch("https://api.brevo.com/v3/smtp/email", {
    method: "post",
    contentType: "application/json",
    headers: {
      "api-key": apiKey,
      Accept: "application/json",
    },
    payload: JSON.stringify({
      sender: { name: senderName, email: senderEmail },
      to: [{ email: toEmail }],
      subject,
      textContent,
      htmlContent,
    }),
    muteHttpExceptions: true,
  });

  const code = response.getResponseCode();
  if (code < 200 || code >= 300) {
    console.error("Brevo API error:", code, response.getContentText());
    throw new Error(`Brevo returned HTTP ${code}`);
  }
}

function getOrCreateVerifiedFirebaseUser(email) {
  const projectId = requireProp("FIREBASE_PROJECT_ID");
  const accessToken = getGoogleOAuthAccessToken();
  const baseUrl = `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}`;
  const authHeaders = { Authorization: `Bearer ${accessToken}` };

  // 1. Look up existing user by email.
  const lookupRes = UrlFetchApp.fetch(`${baseUrl}/accounts:lookup`, {
    method: "post",
    contentType: "application/json",
    headers: authHeaders,
    payload: JSON.stringify({ email: [email] }),
    muteHttpExceptions: true,
  });
  if (lookupRes.getResponseCode() !== 200) {
    console.error("accounts:lookup failed:", lookupRes.getResponseCode(), lookupRes.getContentText());
    throw new Error("Could not look up Firebase user.");
  }
  const lookupData = JSON.parse(lookupRes.getContentText() || "{}");
  const existing = lookupData.users && lookupData.users[0];

  if (existing && existing.localId) {
    const uid = String(existing.localId);
    if (existing.emailVerified !== true) {
      const updateRes = UrlFetchApp.fetch(`${baseUrl}/accounts:update`, {
        method: "post",
        contentType: "application/json",
        headers: authHeaders,
        payload: JSON.stringify({ localId: uid, emailVerified: true }),
        muteHttpExceptions: true,
      });
      if (updateRes.getResponseCode() !== 200) {
        console.error("accounts:update failed:", updateRes.getResponseCode(), updateRes.getContentText());
        throw new Error("Could not mark Firebase email verified.");
      }
    }
    return uid;
  }

  // 2. Create a new verified user.
  const createRes = UrlFetchApp.fetch(`${baseUrl}/accounts`, {
    method: "post",
    contentType: "application/json",
    headers: authHeaders,
    payload: JSON.stringify({
      email,
      emailVerified: true,
      displayName: email.split("@")[0].slice(0, 80),
    }),
    muteHttpExceptions: true,
  });
  if (createRes.getResponseCode() !== 200) {
    console.error("accounts create failed:", createRes.getResponseCode(), createRes.getContentText());
    throw new Error("Could not create Firebase user.");
  }
  const createData = JSON.parse(createRes.getContentText() || "{}");
  if (!createData.localId) {
    throw new Error("Firebase did not return a UID.");
  }
  const newUid = String(createData.localId);
  if (createData.emailVerified !== true) {
    UrlFetchApp.fetch(`${baseUrl}/accounts:update`, {
      method: "post",
      contentType: "application/json",
      headers: authHeaders,
      payload: JSON.stringify({ localId: newUid, emailVerified: true }),
      muteHttpExceptions: true,
    });
  }
  return newUid;
}

function getGoogleOAuthAccessToken() {
  const cache = CacheService.getScriptCache();
  const cached = cache.get("firebase_admin_access_token");
  if (cached) return cached;

  const clientEmail = requireProp("FIREBASE_CLIENT_EMAIL");
  const privateKey = getNormalizedPrivateKey();
  const now = Math.floor(Date.now() / 1000);
  const assertion = signJwtRs256(
    { alg: "RS256", typ: "JWT" },
    {
      iss: clientEmail,
      scope: "https://www.googleapis.com/auth/identitytoolkit",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    },
    privateKey
  );

  const response = UrlFetchApp.fetch("https://oauth2.googleapis.com/token", {
    method: "post",
    contentType: "application/x-www-form-urlencoded",
    payload: {
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    },
    muteHttpExceptions: true,
  });

  if (response.getResponseCode() !== 200) {
    console.error("OAuth token failed:", response.getResponseCode(), response.getContentText());
    throw new Error("Failed to obtain Google OAuth access token.");
  }
  const data = JSON.parse(response.getContentText() || "{}");
  if (!data.access_token) {
    throw new Error("Missing access_token in OAuth response.");
  }
  cache.put("firebase_admin_access_token", String(data.access_token), 3000);
  return String(data.access_token);
}

function createFirebaseCustomToken(uid) {
  const clientEmail = requireProp("FIREBASE_CLIENT_EMAIL");
  const privateKey = getNormalizedPrivateKey();
  const now = Math.floor(Date.now() / 1000);
  return signJwtRs256(
    { alg: "RS256", typ: "JWT" },
    {
      iss: clientEmail,
      sub: clientEmail,
      aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
      iat: now,
      exp: now + 3600,
      uid: String(uid),
    },
    privateKey
  );
}

function signJwtRs256(headerObj, payloadObj, privateKeyPem) {
  const headerB64 = base64UrlEncode(JSON.stringify(headerObj));
  const payloadB64 = base64UrlEncode(JSON.stringify(payloadObj));
  const signingInput = `${headerB64}.${payloadB64}`;
  const sigBytes = Utilities.computeRsaSha256Signature(signingInput, privateKeyPem);
  return `${signingInput}.${base64UrlEncodeBytes(sigBytes)}`;
}

function base64UrlEncode(str) {
  return base64UrlEncodeBytes(Utilities.newBlob(str, "UTF-8").getBytes());
}

function base64UrlEncodeBytes(bytes) {
  return Utilities.base64EncodeWebSafe(bytes).replace(/=+$/g, "");
}

function generateSixDigitOtp() {
  const seed = `${Utilities.getUuid()}:${Date.now()}:${Math.random()}`;
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, seed, Utilities.Charset.UTF_8);
  const value =
    (((bytes[0] & 0xff) << 24) |
      ((bytes[1] & 0xff) << 16) |
      ((bytes[2] & 0xff) << 8) |
      (bytes[3] & 0xff)) >>>
    0;
  return String(100000 + (value % 900000));
}

function hashHex(input) {
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, input, Utilities.Charset.UTF_8);
  return bytes
    .map((b) => ((b & 0xff) + 0x100).toString(16).slice(1))
    .join("");
}

function constantTimeEquals(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function requireProp(name) {
  const val = (PropertiesService.getScriptProperties().getProperty(name) || "").trim();
  if (!val) throw new Error(`Missing ${name} script property.`);
  return val;
}

function getNormalizedPrivateKey() {
  return requireProp("FIREBASE_PRIVATE_KEY").replace(/\\n/g, "\n");
}

function jsonResponse(payload) {
  return ContentService
    .createTextOutput(JSON.stringify(payload))
    .setMimeType(ContentService.MimeType.JSON);
}

// ===============================================================
// Background OS Push Notifications (FCM HTTP v1 - Free Spark Plan)
// ===============================================================

function getFcmAdminAccessToken() {
  const cache = CacheService.getScriptCache();
  const cached = cache.get("firebase_fcm_admin_access_token");
  if (cached) return cached;

  const clientEmail = requireProp("FIREBASE_CLIENT_EMAIL");
  const privateKey = getNormalizedPrivateKey();
  const now = Math.floor(Date.now() / 1000);
  const assertion = signJwtRs256(
    { alg: "RS256", typ: "JWT" },
    {
      iss: clientEmail,
      scope: [
        "https://www.googleapis.com/auth/identitytoolkit",
        "https://www.googleapis.com/auth/datastore",
        "https://www.googleapis.com/auth/firebase.messaging",
      ].join(" "),
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    },
    privateKey
  );

  const response = UrlFetchApp.fetch("https://oauth2.googleapis.com/token", {
    method: "post",
    contentType: "application/x-www-form-urlencoded",
    payload: {
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    },
    muteHttpExceptions: true,
  });

  if (response.getResponseCode() !== 200) {
    console.error("FCM OAuth token failed:", response.getResponseCode(), response.getContentText());
    throw new Error("Failed to obtain Google OAuth access token for FCM.");
  }
  const data = JSON.parse(response.getContentText() || "{}");
  if (!data.access_token) {
    throw new Error("Missing access_token in FCM OAuth response.");
  }
  cache.put("firebase_fcm_admin_access_token", String(data.access_token), 3000);
  return String(data.access_token);
}

function handleSendPush(body) {
  try {
    const idToken = String(body.idToken || "").trim();
    const title = String(body.title || "").trim().slice(0, 120);
    const messageBody = String(body.body || "").trim().slice(0, 300);
    const type = String(body.type || "").trim().slice(0, 40);
    const groupId = String(body.groupId || "").trim().slice(0, 128);
    const groupName = String(body.groupName || "").trim().slice(0, 120);
    const expenseId = String(body.expenseId || "").trim().slice(0, 128);
    const splitId = String(body.splitId || "").trim().slice(0, 128);

    if (!idToken || !title) {
      return jsonResponse({ ok: false, error: "Missing idToken or title." });
    }

    const projectId = requireProp("FIREBASE_PROJECT_ID");
    const accessToken = getFcmAdminAccessToken();
    const authHeaders = { Authorization: `Bearer ${accessToken}` };

    // 1. Verify caller's Firebase ID token
    const verifyRes = UrlFetchApp.fetch(
      `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/accounts:lookup`,
      {
        method: "post",
        contentType: "application/json",
        headers: authHeaders,
        payload: JSON.stringify({ idToken }),
        muteHttpExceptions: true,
      }
    );
    if (verifyRes.getResponseCode() !== 200) {
      return jsonResponse({ ok: false, error: "Invalid Firebase sign-in." });
    }
    const verifyData = JSON.parse(verifyRes.getContentText() || "{}");
    const caller = verifyData.users && verifyData.users[0];
    if (!caller || !caller.localId || caller.emailVerified !== true) {
      return jsonResponse({ ok: false, error: "Verified account required." });
    }
    const callerUid = String(caller.localId);

    // 2. Gather recipient UIDs (direct + resolved from emails)
    const uidSet = new Set();
    if (Array.isArray(body.recipientUids)) {
      body.recipientUids.forEach((u) => {
        const clean = String(u || "").trim();
        if (clean && clean !== callerUid) uidSet.add(clean);
      });
    }
    if (Array.isArray(body.recipientEmails) && body.recipientEmails.length > 0) {
      const cleanEmails = body.recipientEmails
        .map((em) => String(em || "").trim().toLowerCase())
        .filter((em) => EMAIL_PATTERN.test(em));
      if (cleanEmails.length > 0) {
        const emailLookupRes = UrlFetchApp.fetch(
          `https://identitytoolkit.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/accounts:lookup`,
          {
            method: "post",
            contentType: "application/json",
            headers: authHeaders,
            payload: JSON.stringify({ email: cleanEmails }),
            muteHttpExceptions: true,
          }
        );
        if (emailLookupRes.getResponseCode() === 200) {
          const emailData = JSON.parse(emailLookupRes.getContentText() || "{}");
          (emailData.users || []).forEach((u) => {
            if (u && u.localId && String(u.localId) !== callerUid) {
              uidSet.add(String(u.localId));
            }
          });
        }
      }
    }

    if (uidSet.size === 0) {
      return jsonResponse({ ok: true, sent: 0 });
    }

    // 3. Collect FCM tokens from Firestore REST API & send via FCM HTTP v1
    let sentCount = 0;
    const fcmUrl = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`;

    uidSet.forEach((uid) => {
      const listUrl = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/databases/(default)/documents/users/${encodeURIComponent(uid)}/fcmTokens`;
      const listRes = UrlFetchApp.fetch(listUrl, {
        method: "get",
        headers: authHeaders,
        muteHttpExceptions: true,
      });
      if (listRes.getResponseCode() !== 200) return;

      const listData = JSON.parse(listRes.getContentText() || "{}");
      (listData.documents || []).forEach((doc) => {
        const token = doc.fields && doc.fields.token && doc.fields.token.stringValue;
        if (!token) return;

        const sendRes = UrlFetchApp.fetch(fcmUrl, {
          method: "post",
          contentType: "application/json",
          headers: authHeaders,
          payload: JSON.stringify({
            message: {
              token,
              notification: {
                title,
                body: messageBody,
              },
              data: {
                type,
                title,
                body: messageBody,
                groupId,
                groupName,
                expenseId,
                splitId,
              },
              android: {
                priority: "HIGH",
                notification: {
                  channel_id: "expense_tracker_updates",
                },
              },
            },
          }),
          muteHttpExceptions: true,
        });

        const code = sendRes.getResponseCode();
        if (code >= 200 && code < 300) {
          sentCount += 1;
        } else {
          const errText = sendRes.getContentText() || "";
          if (errText.includes("UNREGISTERED") || errText.includes("NOT_FOUND")) {
            UrlFetchApp.fetch(`https://firestore.googleapis.com/v1/${doc.name}`, {
              method: "delete",
              headers: authHeaders,
              muteHttpExceptions: true,
            });
          } else {
            console.warn("FCM send failed:", code, errText);
          }
        }
      });
    });

    return jsonResponse({ ok: true, sent: sentCount });
  } catch (err) {
    console.error("handleSendPush error:", err);
    return jsonResponse({ ok: false, error: "Could not send push notification." });
  }
}
