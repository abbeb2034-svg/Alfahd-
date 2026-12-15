import { createHash, randomUUID } from "node:crypto";
import { getApp, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { hashEmployeePassword, verifyEmployeePassword } from "./password";

initializeApp();

const db = getFirestore(getApp(), "ai-studio-android-ff25069b-5d0f-41ae-a58c-08df076e0397");
const auth = getAuth();
const REGION = "us-central1";
const BOOTSTRAP_ADMIN_EMAIL = "abbeb2034@gmail.com";
const LOGIN_WINDOW_MS = 15 * 60 * 1000;
const MAX_LOGIN_ATTEMPTS = 8;

function normalizedUsername(value: unknown): string {
  if (typeof value !== "string") throw new HttpsError("invalid-argument", "اسم المستخدم غير صالح");
  const username = value.trim().toLowerCase();
  if (username.length < 2 || username.length > 64 || !/^[\p{L}\p{N}_.-]+$/u.test(username)) {
    throw new HttpsError("invalid-argument", "اسم المستخدم يجب أن يكون من 2 إلى 64 حرفًا أو رقمًا");
  }
  return username;
}

function usernameKey(username: string): string {
  return createHash("sha256").update(username, "utf8").digest("hex");
}

function requireBootstrapAdmin(request: { auth?: { uid: string; token: Record<string, unknown> } | null }): string {
  const caller = request.auth;
  if (!caller || caller.token.email !== BOOTSTRAP_ADMIN_EMAIL || caller.token.email_verified !== true) {
    throw new HttpsError("permission-denied", "هذه العملية متاحة لمدير سجل الفهد المعتمد فقط");
  }
  return caller.uid;
}

type TenantManager = { managerUid: string; tenantId: string; canDelegateUserManagement: boolean };

async function requireTenantManager(request: { auth?: { uid: string; token: Record<string, unknown> } | null }): Promise<TenantManager> {
  const caller = request.auth;
  if (!caller) throw new HttpsError("unauthenticated", "يجب تسجيل الدخول أولاً");

  const isBootstrap = caller.token.email === BOOTSTRAP_ADMIN_EMAIL && caller.token.email_verified === true;
  const claimTenant = caller.token.tenantId;
  const tenantId = isBootstrap
    ? caller.uid
    : (typeof claimTenant === "string" && claimTenant.length > 0 ? claimTenant : caller.uid);

  const profile = await db.collection("profiles").doc(caller.uid).get();
  const role = profile.get("role");
  const active = profile.get("isActive") === true;
  const canManageUsers = profile.get("canManageUsers") === true;
  const isManager = isBootstrap || (active && profile.get("ownerUid") === tenantId &&
    (role === "admin" || canManageUsers));
  if (!isManager) throw new HttpsError("permission-denied", "لا تملك صلاحية إنشاء حسابات المستخدمين أو إدارتها");

  return { managerUid: caller.uid, tenantId, canDelegateUserManagement: isBootstrap || role === "admin" || canManageUsers };
}

function cleanText(value: unknown, field: string, max: number): string {
  if (typeof value !== "string") throw new HttpsError("invalid-argument", field + " غير صالح");
  const result = value.trim();
  if (!result || result.length > max) throw new HttpsError("invalid-argument", field + " مطلوب");
  return result;
}

export const createEmployeeAccount = onCall({ region: REGION }, async (request) => {
  const { managerUid, tenantId, canDelegateUserManagement } = await requireTenantManager(request);
  const username = normalizedUsername(request.data?.username);
  const fullName = cleanText(request.data?.fullName, "الاسم الكامل", 150);
  const phone = typeof request.data?.phone === "string" ? request.data.phone.trim().slice(0, 40) : "";
  const requestedRole = request.data?.role;
  const role = requestedRole === "aqil" || requestedRole === "representative" ? requestedRole : "employee";
  const active = request.data?.isActive !== false;
  const password = request.data?.password;
  if (typeof password !== "string" || password.length < 8 || password.length > 128) {
    throw new HttpsError("invalid-argument", "كلمة مرور الموظف يجب ألا تقل عن 8 أحرف");
  }

  const permissions = request.data?.permissions ?? {};
  const allowed = {
    canAddCitizen: permissions.canAddCitizen === true,
    canEditCitizen: permissions.canEditCitizen === true,
    canDeleteCitizen: permissions.canDeleteCitizen === true,
    canViewReports: permissions.canViewReports === true,
    canExport: permissions.canExport === true,
    canManageAid: permissions.canManageAid === true,
    canManageAreas: permissions.canManageAreas === true,
    canManageUsers: canDelegateUserManagement && permissions.canManageUsers === true,
    canBackupRestore: permissions.canBackupRestore === true && canDelegateUserManagement
  };

  const requestedUid = request.data?.requestedUid;
  if (requestedUid !== undefined && (typeof requestedUid !== "string" || !/^[a-zA-Z0-9_-]{20,128}$/.test(requestedUid))) {
    throw new HttpsError("invalid-argument", "معرّف الموظف غير صالح");
  }

  const key = usernameKey(username);
  const usernameRef = db.collection("employee_usernames").doc(key);
  const usernameSnap = await usernameRef.get();
  if (usernameSnap.exists) throw new HttpsError("already-exists", "اسم المستخدم مسجل مسبقًا");

  const uid = (requestedUid as string | undefined) ?? randomUUID().replace(/-/g, "");
  const profileRef = db.collection("profiles").doc(uid);
  const credentialRef = db.collection("employee_credentials").doc(uid);

  await auth.createUser({ uid, displayName: fullName, disabled: !active });
  try {
    const batch = db.batch();
    batch.create(usernameRef, {
      uid,
      ownerUid: tenantId,
      createdBy: managerUid,
      username,
      createdAt: FieldValue.serverTimestamp()
    });
    batch.create(profileRef, {
      ownerUid: tenantId,
      createdBy: managerUid,
      username,
      fullName,
      email: "",
      phone,
      role,
      isActive: active,
      ...allowed,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp()
    });
    batch.create(credentialRef, {
      ownerUid: tenantId,
      usernameKey: key,
      passwordHash: hashEmployeePassword(password),
      updatedAt: FieldValue.serverTimestamp()
    });
    await batch.commit();
  } catch (error) {
    await auth.deleteUser(uid).catch(() => undefined);
    if (error instanceof HttpsError) throw error;
    throw new HttpsError("internal", "تعذر إنشاء حساب الموظف؛ لم يتم حفظ الحساب");
  }

  return { uid, username, fullName, role, isActive: active, ownerUid: tenantId, permissions: allowed };
});

export const setEmployeeAccountActive = onCall({ region: REGION }, async (request) => {
  const { tenantId } = await requireTenantManager(request);
  const uid = cleanText(request.data?.uid, "معرّف الموظف", 128);
  const active = request.data?.active;
  if (typeof active !== "boolean") throw new HttpsError("invalid-argument", "حالة الحساب غير صالحة");

  const profileRef = db.collection("profiles").doc(uid);
  const profile = await profileRef.get();
  if (!profile.exists || profile.get("ownerUid") !== tenantId || uid === request.auth?.uid) {
    throw new HttpsError("not-found", "حساب المستخدم غير موجود ضمن مؤسستك");
  }

  // Auth is changed first so partial failures fail closed rather than leaving access open.
  await auth.updateUser(uid, { disabled: !active });
  if (!active) await auth.revokeRefreshTokens(uid);
  await profileRef.update({ isActive: active, updatedAt: FieldValue.serverTimestamp() });
  return { uid, active };
});

export const resetTenantRegistryData = onCall({ region: REGION }, async (request) => {
  const { managerUid, tenantId } = await requireTenantManager(request);
  const managerProfile = await db.collection("profiles").doc(managerUid).get();
  const isBootstrap = request.auth?.token.email === BOOTSTRAP_ADMIN_EMAIL &&
    request.auth?.token.email_verified === true;
  if (!isBootstrap && managerProfile.get("role") !== "admin") {
    throw new HttpsError("permission-denied", "تصفير بيانات السجل متاح لمدير الجهة فقط");
  }

  // Back up citizen-related records before deletion. Keep accounts, areas, representatives,
  // settings, audit history, and aid program definitions intact.
  const backupId = "registry-reset-" + randomUUID().replace(/-/g, "");
  const backupRef = db.collection("tenant_registry_backups").doc(backupId);
  await backupRef.set({
    ownerUid: tenantId,
    createdBy: managerUid,
    createdAt: FieldValue.serverTimestamp(),
    status: "IN_PROGRESS",
    scope: ["people", "citizen_cards", "identity_documents", "aid_beneficiaries", "aid_distributions"]
  });

  const collections = [
    "citizen_cards",
    "identity_documents",
    "aid_distributions",
    "aid_beneficiaries",
    "people"
  ];
  const deleted: Record<string, number> = {};
  const backedUp: Record<string, number> = {};
  for (const collectionName of collections) {
    let count = 0;
    while (true) {
      const page = await db.collection(collectionName)
        .where("ownerUid", "==", tenantId)
        .limit(200)
        .get();
      if (page.empty) break;

      const backupBatch = db.batch();
      page.docs.forEach((doc) => {
        const backupDoc = backupRef.collection("collections").doc(collectionName)
          .collection("documents").doc(doc.id);
        backupBatch.set(backupDoc, {
          originalId: doc.id,
          originalData: doc.data(),
          backedUpAt: FieldValue.serverTimestamp()
        });
      });
      await backupBatch.commit();

      const verify = await backupRef.collection("collections").doc(collectionName)
        .collection("documents").get();
      if (verify.size < count + page.size) {
        throw new HttpsError("internal", "فشل التحقق من النسخة الاحتياطية؛ لم يتم حذف بيانات المواطنين");
      }

      const deleteBatch = db.batch();
      page.docs.forEach((doc) => deleteBatch.delete(doc.ref));
      await deleteBatch.commit();
      count += page.size;
    }
    deleted[collectionName] = count;
    backedUp[collectionName] = count;
  }

  await backupRef.update({
    status: "COMPLETED",
    completedAt: FieldValue.serverTimestamp(),
    backedUp,
    deleted
  });

  await db.collection("tenant_registry_state").doc(tenantId).set({
    ownerUid: tenantId,
    resetBy: managerUid,
    resetAt: FieldValue.serverTimestamp(),
    backupId
  });

  await db.collection("audit_logs").doc("reset-" + randomUUID().replace(/-/g, "")).set({
    ownerUid: tenantId,
    actorUsername: managerProfile.get("username") ?? "مدير الجهة",
    actionType: "RESET",
    tableName: "registry_data",
    summaryAr: "حذف بيانات المواطنين والبطاقات والوثائق وسجلات الاستلام بعد إنشاء نسخة احتياطية، مع الاحتفاظ بحسابات المستخدمين والحارات والمربعات والممثلين وبرامج المساعدات.",
    backupId,
    createdAt: FieldValue.serverTimestamp()
  });

  return { success: true, tenantId, deleted };
});

export const loginEmployee = onCall({ region: REGION }, async (request) => {
  const username = normalizedUsername(request.data?.username);
  const password = request.data?.password;
  if (typeof password !== "string" || password.length < 1 || password.length > 128) {
    throw new HttpsError("unauthenticated", "اسم المستخدم أو كلمة المرور غير صحيحة");
  }

  const key = usernameKey(username);
  const attemptRef = db.collection("employee_login_attempts").doc(key);
  const now = Date.now();
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(attemptRef);
    const windowStart = snap.exists ? (snap.get("windowStart") as Timestamp).toMillis() : 0;
    const attempts = snap.exists ? Number(snap.get("attempts") ?? 0) : 0;
    if (windowStart > 0 && now - windowStart < LOGIN_WINDOW_MS && attempts >= MAX_LOGIN_ATTEMPTS) {
      throw new HttpsError("resource-exhausted", "محاولات كثيرة. حاول بعد 15 دقيقة");
    }
    tx.set(attemptRef, {
      windowStart: windowStart > 0 && now - windowStart < LOGIN_WINDOW_MS ? snap.get("windowStart") : Timestamp.fromMillis(now),
      attempts: windowStart > 0 && now - windowStart < LOGIN_WINDOW_MS ? attempts + 1 : 1,
      updatedAt: FieldValue.serverTimestamp()
    });
  });

  const usernameSnap = await db.collection("employee_usernames").doc(key).get();
  if (!usernameSnap.exists) throw new HttpsError("unauthenticated", "اسم المستخدم أو كلمة المرور غير صحيحة");
  const uid = usernameSnap.get("uid") as string;
  const ownerUid = usernameSnap.get("ownerUid") as string;
  const [profile, credential] = await Promise.all([
    db.collection("profiles").doc(uid).get(),
    db.collection("employee_credentials").doc(uid).get()
  ]);

  const encodedHash = credential.get("passwordHash");
  if (!profile.exists || !credential.exists || profile.get("ownerUid") !== ownerUid ||
      profile.get("isActive") !== true || !["employee", "aqil", "representative"].includes(String(profile.get("role"))) ||
      typeof encodedHash !== "string" || !verifyEmployeePassword(password, encodedHash)) {
    throw new HttpsError("unauthenticated", "اسم المستخدم أو كلمة المرور غير صحيحة");
  }

  const user = await auth.getUser(uid);
  if (user.disabled) throw new HttpsError("permission-denied", "هذا الحساب معطّل. راجع المدير");

  const accountRole = String(profile.get("role"));
  const customToken = await auth.createCustomToken(uid, {
    tenantId: ownerUid,
    role: accountRole
  });
  await attemptRef.set({ attempts: 0, windowStart: Timestamp.fromMillis(now), updatedAt: FieldValue.serverTimestamp() });
  await db.collection("profiles").doc(uid).update({ lastLoginAt: FieldValue.serverTimestamp() });

  return {
    customToken,
    profile: {
      uid,
      username: profile.get("username"),
      fullName: profile.get("fullName"),
      phone: profile.get("phone") ?? "",
      role: accountRole,
      ownerUid,
      permissions: {
        canAddCitizen: profile.get("canAddCitizen") === true,
        canEditCitizen: profile.get("canEditCitizen") === true,
        canDeleteCitizen: profile.get("canDeleteCitizen") === true,
        canViewReports: profile.get("canViewReports") === true,
        canExport: profile.get("canExport") === true,
        canManageAid: profile.get("canManageAid") === true,
        canManageAreas: profile.get("canManageAreas") === true,
        canManageUsers: profile.get("canManageUsers") === true,
        canBackupRestore: profile.get("canBackupRestore") === true
      }
    }
  };
});
