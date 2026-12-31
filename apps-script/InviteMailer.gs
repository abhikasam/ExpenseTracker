/**
 * Free automatic invitation mailer for Expense Tracker (Brevo HTTP API, no Firebase Blaze plan needed).
 *
 * Setup:
 * 1. Go to https://script.google.com and open your existing InviteMailer project.
 * 2. Paste this entire file into Code.gs and save.
 * 3. Go to Project Settings (gear icon) -> Script Properties -> ensure these properties exist:
 *      - FIREBASE_WEB_API_KEY : Your Firebase Web API key ("current_key" in app/google-services.json)
 *      - BREVO_API_KEY        : Your Brevo transactional API key ("xkeysib-...")
 *      - BREVO_SENDER_EMAIL   : Verified sender email in Brevo
 *      - BREVO_SENDER_NAME    : Expense Tracker (optional)
 * 4. Click Deploy -> Manage deployments -> Edit (pencil) -> Version: "New version" -> Deploy.
 *    (Keeps the same invite_mailer_url and "Anyone" access — no app rebuild needed!)
 */

const MAX_INVITES_PER_USER_PER_HOUR = 20;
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

    sendInviteViaBrevo({
      to,
      nickname,
      groupName,
      inviterEmail: sender.email || "a group member",
      inviterName: sender.displayName || sender.email || "a group member",
      replyToEmail: sender.email || "",
    });

    return jsonResponse({ ok: true });
  } catch (err) {
    console.error("Invite email error:", err);
    return jsonResponse({ ok: false, error: "Couldn't send the invitation email." });
  }
}

function sendInviteViaBrevo(params) {
  const props = PropertiesService.getScriptProperties();
  const apiKey = (props.getProperty("BREVO_API_KEY") || "").trim();
  const senderEmail = (props.getProperty("BREVO_SENDER_EMAIL") || "").trim();
  const senderName = (props.getProperty("BREVO_SENDER_NAME") || "Expense Tracker").trim();

  if (!apiKey || !senderEmail) {
    throw new Error("Missing BREVO_API_KEY or BREVO_SENDER_EMAIL script property.");
  }

  const subject = `You're invited to join ${params.groupName}`;
  const textContent =
    `Hello ${params.nickname},\n\n` +
    `${params.inviterName} (${params.inviterEmail}) invited you to join the ${params.groupName} expense group in Expense Tracker.\n\n` +
    `Sign in to Expense Tracker with this email address (${params.to}) using Google or a 6-digit email code to get started.`;

  const safeNickname = escapeHtml(params.nickname);
  const safeInviterName = escapeHtml(params.inviterName);
  const safeInviterEmail = escapeHtml(params.inviterEmail);
  const safeGroupName = escapeHtml(params.groupName);
  const safeTo = escapeHtml(params.to);

  const htmlContent =
    `<div style="font-family:Arial,sans-serif;max-width:480px;margin:0 auto;padding:24px;border:1px solid #e5ebe7;border-radius:14px;">` +
    `<p style="font-size:12px;letter-spacing:1.2px;color:#6f7e78;font-weight:bold;margin:0 0 8px;">EXPENSE TRACKER</p>` +
    `<h2 style="color:#202f2b;margin:0 0 12px;">You're invited to join ${safeGroupName}</h2>` +
    `<p style="color:#202f2b;font-size:14px;line-height:1.5;margin:0 0 12px;">Hello ${safeNickname},</p>` +
    `<p style="color:#202f2b;font-size:14px;line-height:1.5;margin:0 0 16px;">` +
    `<strong>${safeInviterName}</strong> (${safeInviterEmail}) invited you to join the ` +
    `<strong>${safeGroupName}</strong> expense group in Expense Tracker.</p>` +
    `<p style="color:#6f7e78;font-size:13px;line-height:1.5;margin:0;">` +
    `Open Expense Tracker and sign in with <strong>${safeTo}</strong> (using Google or a 6-digit email code) to get started.</p>` +
    `</div>`;

  const payload = {
    sender: { name: senderName, email: senderEmail },
    to: [{ email: params.to, name: params.nickname }],
    subject,
    textContent,
    htmlContent,
  };
  if (params.replyToEmail) {
    payload.replyTo = { email: params.replyToEmail, name: params.inviterName };
  }

  const response = UrlFetchApp.fetch("https://api.brevo.com/v3/smtp/email", {
    method: "post",
    contentType: "application/json",
    headers: {
      "api-key": apiKey,
      Accept: "application/json",
    },
    payload: JSON.stringify(payload),
    muteHttpExceptions: true,
  });

  const code = response.getResponseCode();
  if (code < 200 || code >= 300) {
    console.error("Brevo invite API error:", code, response.getContentText());
    throw new Error(`Brevo returned HTTP ${code}`);
  }
}

function escapeHtml(text) {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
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
