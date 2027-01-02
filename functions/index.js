const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentUpdated, onDocumentWritten } = require("firebase-functions/v2/firestore");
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

// ===============================================================
// Push Notifications (FCM)
// ===============================================================

async function getTokensForUsers(uids) {
  const uniqueUids = [...new Set(uids.filter((u) => typeof u === "string" && u.trim().length > 0))];
  if (uniqueUids.length === 0) return [];
  const db = getFirestore();
  const entries = [];
  await Promise.all(
    uniqueUids.map(async (uid) => {
      try {
        const snap = await db.collection("users").doc(uid).collection("fcmTokens").get();
        snap.docs.forEach((doc) => {
          const token = doc.get("token");
          if (typeof token === "string" && token.trim().length > 0) {
            entries.push({ uid, docId: doc.id, token: token.trim() });
          }
        });
      } catch (err) {
        console.warn(`Failed reading fcmTokens for ${uid}`, err);
      }
    })
  );
  return entries;
}

async function resolveUidsByEmails(emails) {
  const uniqueEmails = [
    ...new Set(
      emails
        .map((e) => String(e || "").trim().toLowerCase())
        .filter((e) => e.length > 0)
    ),
  ];
  const uids = [];
  await Promise.all(
    uniqueEmails.map(async (email) => {
      try {
        const record = await getAuth().getUserByEmail(email);
        if (record?.uid) uids.push(record.uid);
      } catch (err) {
        if (err?.code !== "auth/user-not-found") {
          console.warn(`Could not resolve UID for ${email}`, err);
        }
      }
    })
  );
  return uids;
}

async function sendPushToUsers(uids, notification, data = {}) {
  const entries = await getTokensForUsers(uids);
  if (entries.length === 0) return;

  const stringData = {
    title: String(notification.title || ""),
    body: String(notification.body || ""),
  };
  Object.entries(data).forEach(([k, v]) => {
    if (v !== null && v !== undefined) stringData[k] = String(v);
  });

  const messaging = getMessaging();
  const db = getFirestore();
  const chunkSize = 500;
  for (let i = 0; i < entries.length; i += chunkSize) {
    const chunk = entries.slice(i, i + chunkSize);
    try {
      const response = await messaging.sendEachForMulticast({
        tokens: chunk.map((e) => e.token),
        notification: {
          title: notification.title,
          body: notification.body,
        },
        data: stringData,
        android: {
          priority: "high",
          notification: {
            channelId: "expense_tracker_updates",
          },
        },
      });
      await Promise.all(
        response.responses.map(async (res, idx) => {
          if (!res.success) {
            const code = res.error?.code || "";
            if (
              code === "messaging/registration-token-not-registered" ||
              code === "messaging/invalid-registration-token"
            ) {
              const bad = chunk[idx];
              await db
                .collection("users")
                .doc(bad.uid)
                .collection("fcmTokens")
                .doc(bad.docId)
                .delete()
                .catch(() => {});
            }
          }
        })
      );
    } catch (err) {
      console.error("FCM multicast send failed", err);
    }
  }
}

function formatAmount(amount) {
  const num = Number(amount || 0);
  if (!Number.isFinite(num)) return "0";
  return num.toLocaleString("en-IN", {
    minimumFractionDigits: num % 1 === 0 ? 0 : 2,
    maximumFractionDigits: 2,
  });
}

function toEmailSet(value) {
  if (!Array.isArray(value)) return new Set();
  return new Set(
    value
      .map((e) => String(e || "").trim().toLowerCase())
      .filter((e) => e.length > 0)
  );
}

/**
 * Triggers push notifications when:
 * - A user is newly invited (email added to pendingInviteEmails)
 * - An invitation is accepted (moved pendingInviteEmails -> memberEmails)
 * - An invitation is declined (moved pendingInviteEmails -> declinedInviteEmails)
 */
exports.onGroupUpdatedNotifyInvites = onDocumentUpdated(
  {
    document: "groups/{groupId}",
    region: "us-central1",
  },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!before || !after || after.isPersonal === true) return;

    const groupId = event.params.groupId;
    const groupName = String(after.name || "Group").trim();
    const ownerUid = String(after.ownerUid || "").trim();
    const inviterLabel = String(after.ownerEmail || "Someone").trim();

    const oldPending = toEmailSet(before.pendingInviteEmails);
    const newPending = toEmailSet(after.pendingInviteEmails);
    const oldMembers = toEmailSet(before.memberEmails);
    const newMembers = toEmailSet(after.memberEmails);
    const oldDeclined = toEmailSet(before.declinedInviteEmails);
    const newDeclined = toEmailSet(after.declinedInviteEmails);

    // 1. Newly invited emails -> notify each invitee
    const newlyInvited = [...newPending].filter((email) => !oldPending.has(email));
    if (newlyInvited.length > 0) {
      const inviteeUids = (await resolveUidsByEmails(newlyInvited)).filter((u) => u !== ownerUid);
      if (inviteeUids.length > 0) {
        await sendPushToUsers(
          inviteeUids,
          {
            title: "Group invitation",
            body: `${inviterLabel} invited you to join ${groupName}`,
          },
          { type: "invite", groupId, groupName }
        );
      }
    }

    // 2. Accepted invitations -> notify the owner
    const accepted = [...newMembers].filter((email) => oldPending.has(email) && !oldMembers.has(email));
    if (ownerUid && accepted.length > 0) {
      await Promise.all(
        accepted.map((email) =>
          sendPushToUsers(
            [ownerUid],
            {
              title: "Invitation accepted",
              body: `${email} joined ${groupName}`,
            },
            { type: "invite_response", groupId, groupName }
          )
        )
      );
    }

    // 3. Declined invitations -> notify the owner
    const declined = [...newDeclined].filter((email) => oldPending.has(email) && !oldDeclined.has(email));
    if (ownerUid && declined.length > 0) {
      await Promise.all(
        declined.map((email) =>
          sendPushToUsers(
            [ownerUid],
            {
              title: "Invitation declined",
              body: `${email} declined your invite to ${groupName}`,
            },
            { type: "invite_response", groupId, groupName }
          )
        )
      );
    }
  }
);

/**
 * Triggers push notifications to all other accepted group members when an expense
 * or settlement is added or edited.
 */
exports.onExpenseWrittenNotifyMembers = onDocumentWritten(
  {
    document: "groups/{groupId}/expenses/{expenseId}",
    region: "us-central1",
  },
  async (event) => {
    const after = event.data?.after?.data();
    // Ignore deletes
    if (!after) return;

    const before = event.data?.before?.data();
    const isCreate = !before;

    const groupId = event.params.groupId;
    const expenseId = event.params.expenseId;
    const db = getFirestore();
    const groupSnap = await db.collection("groups").doc(groupId).get();
    if (!groupSnap.exists) return;
    const groupData = groupSnap.data();
    if (!groupData || groupData.isPersonal === true) return;

    const groupName = String(groupData.name || "Group").trim();
    const actorUid = String((isCreate ? after.createdByUid : after.updatedByUid) || "").trim();
    const actorName = String((isCreate ? after.createdByName : after.updatedByName) || "Someone").trim();
    const isSettlement = after.isSettlement === true;
    const category = String(after.category || "Expense").trim();
    const amountText = formatAmount(after.amount);

    const title = isCreate
      ? isSettlement
        ? `New settlement · ${groupName}`
        : `New expense · ${groupName}`
      : isSettlement
        ? `Settlement edited · ${groupName}`
        : `Expense edited · ${groupName}`;

    const body = isCreate
      ? isSettlement
        ? `${actorName} recorded a settlement of ₹${amountText}`
        : `${actorName} added ${category} · ₹${amountText}`
      : isSettlement
        ? `${actorName} edited a settlement · ₹${amountText}`
        : `${actorName} edited ${category} · ₹${amountText}`;

    const ownerUid = String(groupData.ownerUid || "").trim();
    const memberEmails = [...toEmailSet(groupData.memberEmails)];
    const emailUids = await resolveUidsByEmails(memberEmails);
    const recipientUids = [...new Set([ownerUid, ...emailUids])].filter(
      (uid) => uid && uid !== actorUid
    );

    if (recipientUids.length === 0) return;

    await sendPushToUsers(
      recipientUids,
      { title, body },
      {
        type: "expense",
        groupId,
        groupName,
        expenseId,
        splitId: after.splitId ? String(after.splitId) : "",
      }
    );
  }
);
