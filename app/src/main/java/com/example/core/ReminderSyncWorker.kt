package com.example.core

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.domain.LoanAccount
import com.example.domain.NotificationType
import com.example.domain.RecurringRule
import com.example.domain.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Calendar
import java.util.concurrent.TimeUnit

object ReminderQuietHours {
    fun isInQuietHours(currentHour24: Int, startHour: Long, endHour: Long): Boolean {
        val h = currentHour24.coerceIn(0, 23)
        val s = startHour.toInt().coerceIn(0, 23)
        val e = endHour.toInt().coerceIn(0, 23)
        if (s == e) return false
        return if (s > e) {
            // Spans midnight, e.g., 22:00 to 07:00 IST
            h >= s || h < e
        } else {
            h in s until e
        }
    }

    fun currentIndiaHour24(nowMs: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance(MoneyUtils.INDIA_TIMEZONE).apply { timeInMillis = nowMs }
        return cal.get(Calendar.HOUR_OF_DAY)
    }
}

class ReminderSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val user = Firebase.auth.currentUser ?: return Result.success()
        val uid = user.uid
        return try {
            val db = FirestoreProvider.getDatabase(applicationContext)
            val profileSnap = db.collection("users").document(uid).get().await()
            val profile = profileSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            val wsId = profile?.defaultWorkspaceId?.takeIf { it.isNotBlank() } ?: uid
            val quietStart = profile?.quietHoursStart ?: 22L
            val quietEnd = profile?.quietHoursEnd ?: 7L
            val inAppEnabled = profile?.inAppNotificationsEnabled ?: true
            val emailEnabled = profile?.emailNotificationsEnabled == true
            val recipientEmail = profile?.email?.trim().orEmpty()
            val canQueueEmail = emailEnabled && recipientEmail.contains("@") && recipientEmail.length >= 3
            val inQuietHours = ReminderQuietHours.isInQuietHours(
                currentHour24 = ReminderQuietHours.currentIndiaHour24(),
                startHour = quietStart,
                endHour = quietEnd
            )

            val wsRef = db.collection("workspaces").document(wsId)
            val wsSnap = wsRef.get().await()
            if (!wsSnap.exists()) return Result.success()
            val ownerUid = wsSnap.getString("ownerUid") ?: uid
            val members = (wsSnap.get("memberUids") as? List<*>)?.filterIsInstance<String>()?.ifEmpty { listOf(uid) } ?: listOf(uid)

            val now = System.currentTimeMillis()
            val threeDaysAhead = now + 3L * 24 * 60 * 60 * 1000
            var alertCounter = 2000

            val loanSnaps = wsRef.collection("loans")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val loans = loanSnaps.toObjects(LoanAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            for (loan in loans) {
                if (loan.status == "ACTIVE" && loan.nextEmiDateEpochMs in now..threeDaysAhead) {
                    val dedupeKey = "emi_due_${loan.id}_${loan.nextEmiDateEpochMs}"
                    val docId = dedupeKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
                    val title = "Upcoming EMI: ${loan.loanName}"
                    val msg = "${MoneyUtils.formatInr(loan.emiPaise)} due on ${MoneyUtils.formatDateDdMmmYyyy(loan.nextEmiDateEpochMs)}."
                    val notifRef = wsRef.collection("notifications").document(docId)
                    if (!notifRef.get().await().exists()) {
                        notifRef.set(
                            mapOf(
                                "workspaceId" to wsId,
                                "ownerUid" to ownerUid,
                                "memberUids" to members,
                                "type" to NotificationType.UPCOMING_EMI.name,
                                "title" to title.take(120),
                                "message" to msg.take(400),
                                "read" to false,
                                "actionRoute" to "loans",
                                "dedupeKey" to dedupeKey.take(160),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    if (canQueueEmail) {
                        val eqId = "eq_$docId".take(120)
                        val eqRef = wsRef.collection("emailQueue").document(eqId)
                        if (!eqRef.get().await().exists()) {
                            eqRef.set(
                                mapOf(
                                    "workspaceId" to wsId,
                                    "ownerUid" to ownerUid,
                                    "memberUids" to members,
                                    "recipientEmail" to recipientEmail.take(160),
                                    "notificationType" to NotificationType.UPCOMING_EMI.name,
                                    "subject" to "[Shivam Ledger] $title".take(160),
                                    "body" to msg.take(1000),
                                    "status" to "PENDING_BACKEND",
                                    "dedupeKey" to dedupeKey.take(160),
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                    if (inAppEnabled && !inQuietHours) {
                        LocalNotificationHelper.showReminderNotification(
                            context = applicationContext,
                            id = alertCounter++,
                            title = title,
                            message = msg
                        )
                    }
                }
            }

            val ruleSnaps = wsRef.collection("recurringRules")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val rules = ruleSnaps.toObjects(RecurringRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            for (rule in rules) {
                if (!rule.active) continue
                val windowMs = rule.reminderDaysBefore.coerceIn(1L, 30L) * 24L * 60L * 60L * 1000L
                if (rule.nextDueEpochMs <= now + windowMs) {
                    val isOverdue = rule.nextDueEpochMs < now
                    val dedupeKey = "bill_rem_${rule.id}_${rule.nextDueEpochMs}"
                    val docId = dedupeKey.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
                    val title = if (isOverdue) "Overdue Bill: ${rule.title}" else "Upcoming Bill: ${rule.title}"
                    val msg = "${MoneyUtils.formatInr(rule.amountPaise)} due ${MoneyUtils.formatDateDdMmmYyyy(rule.nextDueEpochMs)}."
                    val nType = if (isOverdue) NotificationType.OVERDUE_PAYMENT else NotificationType.DUE_BILL
                    val notifRef = wsRef.collection("notifications").document(docId)
                    if (!notifRef.get().await().exists()) {
                        notifRef.set(
                            mapOf(
                                "workspaceId" to wsId,
                                "ownerUid" to ownerUid,
                                "memberUids" to members,
                                "type" to nType.name,
                                "title" to title.take(120),
                                "message" to msg.take(400),
                                "read" to false,
                                "actionRoute" to "recurring",
                                "dedupeKey" to dedupeKey.take(160),
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                    if (canQueueEmail) {
                        val eqId = "eq_$docId".take(120)
                        val eqRef = wsRef.collection("emailQueue").document(eqId)
                        if (!eqRef.get().await().exists()) {
                            eqRef.set(
                                mapOf(
                                    "workspaceId" to wsId,
                                    "ownerUid" to ownerUid,
                                    "memberUids" to members,
                                    "recipientEmail" to recipientEmail.take(160),
                                    "notificationType" to nType.name,
                                    "subject" to "[Shivam Ledger] $title".take(160),
                                    "body" to msg.take(1000),
                                    "status" to "PENDING_BACKEND",
                                    "dedupeKey" to dedupeKey.take(160),
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                    if (inAppEnabled && !inQuietHours) {
                        LocalNotificationHelper.showReminderNotification(
                            context = applicationContext,
                            id = alertCounter++,
                            title = title,
                            message = msg
                        )
                    }
                }
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ReminderSyncWorker", "Reminder sync deferred: ${e.message}")
            Result.retry()
        }
    }
}

object ReminderScheduler {
    private const val PERIODIC_WORK_NAME = "shivam_ledger_periodic_reminders"
    private const val IMMEDIATE_WORK_NAME = "shivam_ledger_immediate_reminders"

    fun schedulePeriodic(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<ReminderSyncWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun triggerImmediateCheck(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<ReminderSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancel(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }
}
