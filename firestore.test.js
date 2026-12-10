const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_shivam_123";
const BOB_UID = "bob_other_456";
const FAMILY_UID = "priya_family_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function ts(offsetMs = -2000) {
  return new Date(Date.now() + offsetMs);
}

async function seedAliceWorkspace() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const created = ts(-10000);
    await db.collection("workspaces").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      name: "Shivam Personal Ledger",
      currency: "INR",
      timezone: "Asia/Kolkata",
      autoApproveEnabled: true,
      autoApproveThreshold: 95,
      familySharingEnabled: false,
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    });
    await db
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("accounts")
      .doc("acc_hdfc_1")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        memberUids: [ALICE_UID],
        accountName: "HDFC Salary",
        bankName: "HDFC Bank",
        accountType: "SAVINGS",
        lastFourDigits: "4821",
        openingBalancePaise: 15000000,
        currentBalancePaise: 15000000,
        creditLimitPaise: 0,
        openingDateEpochMs: Date.now() - 86400000,
        status: "ACTIVE",
        reconciledStatus: "RECONCILED",
        createdAt: created,
        updatedAt: created,
      });
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied across users, workspaces, accounts, and transactions", async () => {
  await seedAliceWorkspace();
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("workspaces").doc(ALICE_UID).get());
  await assertFails(
    unauth
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("accounts")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(
    unauth
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_1")
      .set({ amountPaise: 10000 })
  );
});

test("User profile: owner can create/update with valid INR defaults; cross-user and ghost fields denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = ts(-5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Shivam",
      email: "shivam@example.com",
      currency: "INR",
      timezone: "Asia/Kolkata",
      dateFormat: "DD MMM YYYY",
      financialYearStartMonth: 4,
      inAppNotificationsEnabled: true,
      emailNotificationsEnabled: false,
      quietHoursStart: 22,
      quietHoursEnd: 7,
      aiConsentGranted: false,
      defaultWorkspaceId: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: ts(-1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Shivam B",
      updatedAt: ts(60000),
    })
  );
});

test("Double-entry ledger, paise integer validation, and append-only journal protection", async () => {
  await seedAliceWorkspace();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = ts(-3000);

  const txPayload = {
    workspaceId: ALICE_UID,
    ownerUid: ALICE_UID,
    memberUids: [ALICE_UID],
    transactionEpochMs: Date.now() - 1000,
    dateLabel: "10 Dec 2026",
    timeLabel: "17:30",
    monthKey: "2026-12",
    amountPaise: 50000,
    transactionType: "EXPENSE",
    mainCategory: "Groceries",
    subcategory: "Vegetables",
    paymentMethod: "UPI",
    upiApp: "GOOGLE_PAY",
    sourceAccountId: "acc_hdfc_1",
    destinationAccountId: "",
    merchant: "BigBasket",
    recipient: "BigBasket",
    description: "Weekly groceries",
    notes: "",
    tags: ["home"],
    transactionSource: "MANUAL",
    referenceNumber: "UPI493021",
    importBatchId: "",
    idempotencyKey: "manual_1",
    status: "POSTED",
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_1")
      .set(txPayload)
  );

  // Float amount rejected
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_float")
      .set({ ...txPayload, amountPaise: 500.25, idempotencyKey: "manual_float" })
  );

  // Append-only journal entry create succeeds; update/delete fail
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("journalEntries")
      .doc("je_1")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        memberUids: [ALICE_UID],
        transactionId: "tx_1",
        debitAccountCode: "EXPENSE:Groceries",
        creditAccountCode: "ASSET:acc_hdfc_1",
        amountPaise: 50000,
        memo: "BigBasket",
        reversalOfEntryId: "",
        createdAt: now,
      })
  );

  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("journalEntries")
      .doc("je_1")
      .update({ amountPaise: 10000 })
  );
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("journalEntries")
      .doc("je_1")
      .delete()
  );

  // Filtered query succeeds; unfiltered query fails
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .get()
  );

  // Cross-user read & write denied
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_bob")
      .set({ ...txPayload, idempotencyKey: "bob_forged" })
  );
});

test("Raw bank statements are immutable and owner-only by default", async () => {
  await seedAliceWorkspace();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const familyDb = testEnv
    .authenticatedContext(FAMILY_UID, {
      email: "priya@example.com",
      email_verified: true,
    })
    .firestore();
  const now = ts(-3000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("members")
      .doc(FAMILY_UID)
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        userId: FAMILY_UID,
        invitedEmail: "priya@example.com",
        displayName: "Priya",
        role: "VIEWER",
        status: "ACTIVE",
        canViewAccounts: true,
        canEditTransactions: false,
        canViewLoans: true,
        canViewBudgets: true,
        canViewSavings: true,
        canViewReports: true,
        canViewStatements: false,
        expiresAtEpochMs: 0,
        memberUids: [ALICE_UID, FAMILY_UID],
        createdAt: now,
        updatedAt: now,
      });
  });

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("statementImports")
      .doc("imp_1")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        statementAllowedUids: [ALICE_UID],
        fileName: "hdfc_dec.csv",
        bankName: "HDFC Bank",
        accountId: "acc_hdfc_1",
        fileFormat: "CSV",
        periodLabel: "Dec 2026",
        extractionStatus: "COMPLETED",
        openingBalancePaise: 15000000,
        creditsTotalPaise: 10000000,
        debitsTotalPaise: 50000,
        statementClosingPaise: 24950000,
        calculatedClosingPaise: 24950000,
        balanceMismatch: false,
        autoApprovedCount: 1,
        reviewRequiredCount: 0,
        duplicateCount: 0,
        errorSummary: "",
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("statementImports")
      .doc("imp_1")
      .collection("rawRows")
      .doc("row_1")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        statementAllowedUids: [ALICE_UID],
        importBatchId: "imp_1",
        rowRef: "R1",
        rawDate: "10 Dec 2026",
        valueDate: "10 Dec 2026",
        rawNarration: "UPI-BIGBASKET-9912",
        debitPaise: 50000,
        creditPaise: 0,
        balancePaise: 14950000,
        referenceNumber: "UPI9912",
        parseError: "",
        createdAt: now,
      })
  );

  // Raw row cannot be altered or deleted even by owner
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("statementImports")
      .doc("imp_1")
      .collection("rawRows")
      .doc("row_1")
      .update({ rawNarration: "Tampered" })
  );

  // Viewer without statement permission cannot access rawRows or post transactions
  await assertFails(
    familyDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("statementImports")
      .doc("imp_1")
      .collection("rawRows")
      .doc("row_1")
      .get()
  );
  await assertFails(
    familyDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_viewer")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        memberUids: [ALICE_UID, FAMILY_UID],
        transactionEpochMs: Date.now(),
        dateLabel: "10 Dec 2026",
        timeLabel: "18:00",
        monthKey: "2026-12",
        amountPaise: 1000,
        transactionType: "EXPENSE",
        mainCategory: "Food",
        subcategory: "",
        paymentMethod: "CASH",
        upiApp: "NONE",
        sourceAccountId: "acc_hdfc_1",
        destinationAccountId: "",
        merchant: "Tea",
        recipient: "",
        description: "Tea",
        notes: "",
        tags: [],
        transactionSource: "MANUAL",
        referenceNumber: "",
        importBatchId: "",
        idempotencyKey: "viewer_attempt",
        status: "POSTED",
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Family invite: email spoofing (email_verified=false) and role self-escalation denied", async () => {
  await seedAliceWorkspace();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = ts(-3000);

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("members")
      .doc("invite_priya")
      .set({
        workspaceId: ALICE_UID,
        ownerUid: ALICE_UID,
        userId: "pending",
        invitedEmail: "priya@example.com",
        displayName: "Priya",
        role: "VIEWER",
        status: "INVITED",
        canViewAccounts: true,
        canEditTransactions: false,
        canViewLoans: true,
        canViewBudgets: true,
        canViewSavings: true,
        canViewReports: true,
        canViewStatements: false,
        expiresAtEpochMs: Date.now() + 86400000,
        memberUids: [ALICE_UID],
        createdAt: now,
        updatedAt: now,
      })
  );

  // Unverified email spoof rejected
  const spoofDb = testEnv
    .authenticatedContext(FAMILY_UID, {
      email: "priya@example.com",
      email_verified: false,
    })
    .firestore();
  await assertFails(
    spoofDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("members")
      .doc("invite_priya")
      .get()
  );

  // Verified user cannot elevate role from VIEWER to OWNER when accepting
  const verifiedPriya = testEnv
    .authenticatedContext(FAMILY_UID, {
      email: "priya@example.com",
      email_verified: true,
    })
    .firestore();
  await assertFails(
    verifiedPriya
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("members")
      .doc("invite_priya")
      .update({
        userId: FAMILY_UID,
        status: "ACTIVE",
        role: "OWNER",
        memberUids: [ALICE_UID, FAMILY_UID],
        updatedAt: ts(-1000),
      })
  );

  // Valid acceptance keeping VIEWER role succeeds
  await assertSucceeds(
    verifiedPriya
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("members")
      .doc("invite_priya")
      .update({
        userId: FAMILY_UID,
        status: "ACTIVE",
        memberUids: [ALICE_UID, FAMILY_UID],
        updatedAt: ts(-1000),
      })
  );
});

test("Email queue: allows PENDING_BACKEND enqueue for member; rejects forged SENT status, client tampering, and cross-user access", async () => {
  await seedAliceWorkspace();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = ts(-3000);

  const validQueueItem = {
    workspaceId: ALICE_UID,
    ownerUid: ALICE_UID,
    memberUids: [ALICE_UID],
    recipientEmail: "shivam@example.com",
    notificationType: "UPCOMING_EMI",
    subject: "[Shivam Ledger] Upcoming EMI",
    body: "₹12,000.00 due in 2 days.",
    status: "PENDING_BACKEND",
    dedupeKey: "emi_due_1",
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_1")
      .set(validQueueItem)
  );

  // Client cannot forge SENT status
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_forged")
      .set({ ...validQueueItem, status: "SENT", dedupeKey: "emi_due_forged" })
  );

  // Client cannot update or delete queued email items
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_1")
      .update({ status: "SENT", updatedAt: ts(-1000) })
  );
  await assertFails(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_1")
      .delete()
  );

  // Cross-user read & enqueue denied
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_bob")
      .set({ ...validQueueItem, dedupeKey: "bob_attempt" })
  );
});

test("First-time bootstrap: owner can check non-existent personal workspace, budget, and emailQueue doc before creation while cross-user checks fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = ts(-2000);

  // Non-existent personal workspace check must succeed for Alice and fail for Bob
  await assertSucceeds(aliceDb.collection("workspaces").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("workspaces").doc(ALICE_UID).get());

  // Create Alice workspace, then verify non-existent budget and emailQueue existence checks succeed for Alice and fail for Bob
  await assertSucceeds(
    aliceDb.collection("workspaces").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      name: "Shivam Personal Ledger",
      currency: "INR",
      timezone: "Asia/Kolkata",
      autoApproveEnabled: true,
      autoApproveThreshold: 95,
      familySharingEnabled: false,
      memberUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("budgets")
      .doc("2026-12_OVERALL")
      .get()
  );
  await assertSucceeds(
    aliceDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("emailQueue")
      .doc("eq_nonexistent")
      .get()
  );
  await assertFails(
    bobDb
      .collection("workspaces")
      .doc(ALICE_UID)
      .collection("budgets")
      .doc("2026-12_OVERALL")
      .get()
  );
});

test("Exact ensureUserAndPersonalWorkspace bootstrap sequence succeeds and subsequent sign-in reads pass", async () => {
  const shivamUid = "1Ide9XOpOfeaYNj8usxT5IhuB8o1";
  const shivamDb = testEnv
    .authenticatedContext(shivamUid, {
      email: "sshivambaghel123@gmail.com",
      email_verified: true,
    })
    .firestore();
  const now = ts(-2000);

  const userRef = shivamDb.collection("users").doc(shivamUid);
  const userSnap = await assertSucceeds(userRef.get());
  if (!userSnap.exists) {
    await assertSucceeds(
      userRef.set({
        userId: shivamUid,
        displayName: "Shivam",
        email: "sshivambaghel123@gmail.com",
        currency: "INR",
        timezone: "Asia/Kolkata",
        dateFormat: "DD MMM YYYY",
        financialYearStartMonth: 4,
        inAppNotificationsEnabled: true,
        emailNotificationsEnabled: false,
        quietHoursStart: 22,
        quietHoursEnd: 7,
        aiConsentGranted: false,
        defaultWorkspaceId: shivamUid,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  const wsRef = shivamDb.collection("workspaces").doc(shivamUid);
  const wsSnap = await assertSucceeds(wsRef.get());
  if (!wsSnap.exists) {
    await assertSucceeds(
      wsRef.set({
        ownerUid: shivamUid,
        name: "Personal's Ledger",
        currency: "INR",
        timezone: "Asia/Kolkata",
        autoApproveEnabled: true,
        autoApproveThreshold: 95,
        familySharingEnabled: false,
        memberUids: [shivamUid],
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Subsequent sign-in reads, existence checks, and list queries must also succeed
  await assertSucceeds(userRef.get());
  await assertSucceeds(wsRef.get());
  await assertSucceeds(wsRef.collection("notifications").doc("emi_due_check").get());
  await assertSucceeds(
    shivamDb
      .collection("workspaces")
      .where("memberUids", "array-contains", shivamUid)
      .get()
  );
});
