const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineInt, defineSecret, defineString } = require("firebase-functions/params");
const nodemailer = require("nodemailer");

initializeApp();

const smtpHost = defineString("SMTP_HOST", { default: "smtp.gmail.com" });
const smtpPort = defineInt("SMTP_PORT", { default: 587 });
const smtpFrom = defineString("SMTP_FROM");
const smtpUser = defineSecret("SMTP_USER");
const smtpPassword = defineSecret("SMTP_PASSWORD");

exports.sendGroupInvitation = onCall(
  {
    secrets: [smtpUser, smtpPassword],
    maxInstances: 3,
    region: "us-central1",
  },
  async (request) => {
    if (!request.auth || request.auth.token.email_verified !== true) {
      throw new HttpsError("permission-denied", "Verify your account before inviting people.");
    }

    const to = String(request.data?.to ?? "").trim();
    const suppliedNickname = String(request.data?.nickname ?? "").trim();
    const nickname = suppliedNickname || to.split("@")[0];
    const groupName = String(request.data?.groupName ?? "").trim();
    const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailPattern.test(to) || !nickname || nickname.length > 80 ||
        !groupName || groupName.length > 120) {
      throw new HttpsError("invalid-argument", "Enter a valid email and group name, and use a nickname of 80 characters or fewer.");
    }

    const host = smtpHost.value().trim();
    const from = smtpFrom.value().trim();
    const user = smtpUser.value().trim();
    const password = smtpPassword.value();
    if (!host || !from || !user || !password || !emailPattern.test(from)) {
      throw new HttpsError(
        "failed-precondition",
        "Set a valid SMTP host, sender address, and SMTP credentials before sending invitations."
      );
    }

    const port = smtpPort.value();
    const inviterEmail = request.auth.token.email || "a group member";
    const inviterName = request.auth.token.name || inviterEmail;
    try {
      const transport = nodemailer.createTransport({
        host,
        port,
        secure: port === 465,
        auth: { user, pass: password },
        connectionTimeout: 10000,
        greetingTimeout: 10000,
        socketTimeout: 20000,
      });
      await transport.sendMail({
        from: { name: "Expense Tracker", address: from },
        to,
        subject: `You're invited to join ${groupName}`,
        text: `Hello!,\n\n${inviterName} (${inviterEmail}) invited you to join the ${groupName} expense group in Expense Tracker.\n\nSign in to Expense Tracker with this email address to get started.`,
      });
      let invitedUid = null;
      try {
        const userRecord = await getAuth().getUserByEmail(to);
        invitedUid = userRecord.uid;
      } catch (lookupError) {
        if (lookupError?.code !== "auth/user-not-found") {
          console.warn("Could not resolve invited user UID", lookupError);
        }
      }
      return { sent: true, invitedUid };
    } catch (error) {
      if (error instanceof HttpsError) throw error;
      console.error("Group invitation email failed", error);
      throw new HttpsError("unavailable", "The invitation email could not be sent. Check SMTP configuration.");
    }
  }
);
