package com.example.data

import android.util.Log
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.domain.AuditLog
import com.example.domain.UserProfile
import com.example.domain.Workspace
import com.example.domain.WorkspaceMember
import com.example.domain.WorkspaceRole
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class WorkspaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    suspend fun ensureUserAndPersonalWorkspace(): Result<String> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        var currentPath = "users/$uid"
        var currentOp = OperationType.GET
        return try {
            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                currentOp = OperationType.CREATE
                val displayName = user.displayName?.takeIf { it.isNotBlank() }?.take(80) ?: "Shivam"
                val email = user.email.orEmpty().take(160)
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to displayName,
                        "email" to email,
                        "currency" to "INR",
                        "timezone" to "Asia/Kolkata",
                        "dateFormat" to "DD MMM YYYY",
                        "financialYearStartMonth" to 4L,
                        "inAppNotificationsEnabled" to true,
                        "emailNotificationsEnabled" to false,
                        "quietHoursStart" to 22L,
                        "quietHoursEnd" to 7L,
                        "aiConsentGranted" to false,
                        "defaultWorkspaceId" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            currentPath = "workspaces/$uid"
            currentOp = OperationType.GET
            val wsRef = db.collection("workspaces").document(uid)
            val wsSnap = wsRef.get().await()
            if (!wsSnap.exists()) {
                currentOp = OperationType.CREATE
                val displayName = user.displayName?.takeIf { it.isNotBlank() }?.take(40) ?: "Personal"
                wsRef.set(
                    mapOf(
                        "ownerUid" to uid,
                        "name" to "$displayName's Ledger",
                        "currency" to "INR",
                        "timezone" to "Asia/Kolkata",
                        "autoApproveEnabled" to true,
                        "autoApproveThreshold" to 95L,
                        "familySharingEnabled" to false,
                        "memberUids" to listOf(uid),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val current = auth.currentUser?.uid
        if (current.isNullOrBlank() || current != uid) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeWorkspaces(uid: String): Flow<List<Workspace>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces"
        emitAll(
            db.collection("workspaces")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap -> snap.toObjects(Workspace::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMembers(workspaceId: String, currentUserId: String): Flow<List<WorkspaceMember>> = flow {
        if (auth.currentUser?.uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "workspaces/$workspaceId/members"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("members")
                .whereArrayContains("memberUids", currentUserId)
                .snapshots()
                .map { snap -> snap.toObjects(WorkspaceMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == currentUserId) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateUserPreferences(
        displayName: String,
        inAppNotificationsEnabled: Boolean,
        emailNotificationsEnabled: Boolean,
        quietHoursStart: Long,
        quietHoursEnd: Long,
        aiConsentGranted: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            require(displayName.trim().isNotEmpty()) { "Display name cannot be empty." }
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().take(80),
                    "inAppNotificationsEnabled" to inAppNotificationsEnabled,
                    "emailNotificationsEnabled" to emailNotificationsEnabled,
                    "quietHoursStart" to quietHoursStart.coerceIn(0L, 23L),
                    "quietHoursEnd" to quietHoursEnd.coerceIn(0L, 23L),
                    "aiConsentGranted" to aiConsentGranted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspaceSettings(
        workspaceId: String,
        name: String,
        autoApproveEnabled: Boolean,
        autoApproveThreshold: Long,
        familySharingEnabled: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId"
        return try {
            require(name.trim().isNotEmpty()) { "Workspace name is required." }
            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "name" to name.trim().take(80),
                    "autoApproveEnabled" to autoApproveEnabled,
                    "autoApproveThreshold" to autoApproveThreshold.coerceIn(50L, 100L),
                    "familySharingEnabled" to familySharingEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog(
                workspaceId = workspaceId,
                ownerUid = uid,
                memberUids = listOf(uid),
                action = "WORKSPACE_SETTINGS_UPDATED",
                targetType = "WORKSPACE",
                targetId = workspaceId,
                summary = "Auto-approve=$autoApproveEnabled ($autoApproveThreshold%), Family sharing=$familySharingEnabled"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun inviteFamilyMember(
        workspace: Workspace,
        email: String,
        displayName: String,
        role: WorkspaceRole,
        canViewAccounts: Boolean,
        canEditTransactions: Boolean,
        canViewLoans: Boolean,
        canViewBudgets: Boolean,
        canViewSavings: Boolean,
        canViewReports: Boolean,
        canViewStatements: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/members"
        return try {
            val cleanEmail = email.trim().lowercase()
            require(cleanEmail.contains("@") && cleanEmail.length >= 5) { "Enter a valid family member email." }
            require(role != WorkspaceRole.OWNER) { "Ownership cannot be assigned via invitation." }

            val docRef = db.collection("workspaces").document(workspace.id).collection("members").document()
            val expiresAt = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000
            docRef.set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "userId" to "pending_${docRef.id}",
                    "invitedEmail" to cleanEmail,
                    "displayName" to displayName.trim().ifBlank { cleanEmail.substringBefore("@") }.take(80),
                    "role" to role.name,
                    "status" to "INVITED",
                    "canViewAccounts" to canViewAccounts,
                    "canEditTransactions" to (canEditTransactions && role != WorkspaceRole.VIEWER),
                    "canViewLoans" to canViewLoans,
                    "canViewBudgets" to canViewBudgets,
                    "canViewSavings" to canViewSavings,
                    "canViewReports" to canViewReports,
                    "canViewStatements" to canViewStatements,
                    "expiresAtEpochMs" to expiresAt,
                    "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (!workspace.familySharingEnabled) {
                db.collection("workspaces").document(workspace.id).update(
                    mapOf(
                        "familySharingEnabled" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            writeAuditLog(
                workspaceId = workspace.id,
                ownerUid = workspace.ownerUid,
                memberUids = workspace.memberUids.ifEmpty { listOf(uid) },
                action = "FAMILY_INVITE_SENT",
                targetType = "MEMBER",
                targetId = docRef.id,
                summary = "Invited $cleanEmail as ${role.label}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemberPermissions(
        workspace: Workspace,
        memberId: String,
        role: WorkspaceRole,
        status: String,
        canViewAccounts: Boolean,
        canEditTransactions: Boolean,
        canViewLoans: Boolean,
        canViewBudgets: Boolean,
        canViewSavings: Boolean,
        canViewReports: Boolean,
        canViewStatements: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/members/$memberId"
        return try {
            require(role != WorkspaceRole.OWNER) { "Cannot assign OWNER role." }
            db.collection("workspaces").document(workspace.id)
                .collection("members").document(memberId)
                .update(
                    mapOf(
                        "role" to role.name,
                        "status" to status,
                        "canViewAccounts" to canViewAccounts,
                        "canEditTransactions" to (canEditTransactions && role != WorkspaceRole.VIEWER),
                        "canViewLoans" to canViewLoans,
                        "canViewBudgets" to canViewBudgets,
                        "canViewSavings" to canViewSavings,
                        "canViewReports" to canViewReports,
                        "canViewStatements" to canViewStatements,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            writeAuditLog(
                workspaceId = workspace.id,
                ownerUid = workspace.ownerUid,
                memberUids = workspace.memberUids.ifEmpty { listOf(uid) },
                action = "FAMILY_PERMISSION_UPDATED",
                targetType = "MEMBER",
                targetId = memberId,
                summary = "Updated member to ${role.label}, status=$status"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFamilyMember(workspace: Workspace, member: WorkspaceMember): Result<Unit> {
        val uid = requireUserId()
        val path = "workspaces/${workspace.id}/members/${member.id}"
        return try {
            db.collection("workspaces").document(workspace.id)
                .collection("members").document(member.id)
                .delete().await()
            if (member.userId.isNotBlank() && !member.userId.startsWith("pending_")) {
                val updatedMembers = workspace.memberUids.filter { it != member.userId }.ifEmpty { listOf(workspace.ownerUid) }
                db.collection("workspaces").document(workspace.id).update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            writeAuditLog(
                workspaceId = workspace.id,
                ownerUid = workspace.ownerUid,
                memberUids = workspace.memberUids.ifEmpty { listOf(uid) },
                action = "FAMILY_MEMBER_REMOVED",
                targetType = "MEMBER",
                targetId = member.id,
                summary = "Revoked and removed ${member.invitedEmail}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePersonalAccountAndWorkspace(workspaceId: String): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        return try {
            val subcollections = listOf(
                "accounts", "categories", "transactions", "loans",
                "loanInstallments", "budgets", "recurringRules", "savingsGoals", "notifications"
            )
            val wsRef = db.collection("workspaces").document(workspaceId)
            for (sub in subcollections) {
                val docs = wsRef.collection(sub).whereArrayContains("memberUids", uid).get().await()
                for (doc in docs.documents) {
                    doc.reference.delete().await()
                }
            }
            wsRef.delete().await()
            db.collection("users").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("WorkspaceRepo", "Account deletion cleanup error", e)
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun writeAuditLog(
        workspaceId: String,
        ownerUid: String,
        memberUids: List<String>,
        action: String,
        targetType: String,
        targetId: String,
        summary: String
    ) {
        val actor = auth.currentUser?.uid ?: return
        db.collection("workspaces").document(workspaceId).collection("auditLogs").document()
            .set(
                mapOf(
                    "workspaceId" to workspaceId,
                    "ownerUid" to ownerUid,
                    "memberUids" to memberUids,
                    "actorUid" to actor,
                    "action" to action.take(64),
                    "targetType" to targetType.take(64),
                    "targetId" to targetId.take(128),
                    "summary" to summary.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }
}
