package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.LocalNotificationHelper
import com.example.domain.AppNotification
import com.example.domain.AuditLog
import com.example.domain.CategoryRule
import com.example.domain.ReconciliationRun
import com.example.domain.UserProfile
import com.example.domain.Workspace
import com.example.domain.WorkspaceMember
import com.example.domain.WorkspaceRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.LocalFinancialColors

@Composable
fun NotificationsScreen(
    notifications: List<AppNotification>,
    emailQueueCount: Int = 0,
    onMarkRead: (String) -> Unit,
    onTriggerReminderCheck: () -> Unit = {},
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val finColors = LocalFinancialColors.current
    var unreadOnly by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            LocalNotificationHelper.showReminderNotification(
                context = context,
                id = 1001,
                title = "Shivam Ledger Alerts Active",
                message = "EMI, budget, and statement import reminders are enabled."
            )
        }
    }

    val list = remember(notifications, unreadOnly) {
        val sorted = notifications.sortedByDescending { it.createdAt?.seconds ?: 0L }
        if (unreadOnly) sorted.filter { !it.read } else sorted
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(title = "Notifications & Reminders", subtitle = "WorkManager local reminders + Firestore alerts (22:00–07:00 IST quiet hours)")
        }
        item {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Delivery Status: In-app alerts and WorkManager device reminders are active. Email queue ($emailQueueCount PENDING_BACKEND) is prepared for a future trusted SMTP backend; outbound email is not active yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !unreadOnly, onClick = { unreadOnly = false }, label = { Text("All (${notifications.size})") })
                FilterChip(selected = unreadOnly, onClick = { unreadOnly = true }, label = { Text("Unread (${notifications.count { !it.read }})") })
                OutlinedButton(
                    onClick = onTriggerReminderCheck,
                    modifier = Modifier.testTag("run_workmanager_check_button")
                ) {
                    Text("Check Reminders")
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item {
                OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Enable Device Push Notifications")
                }
            }
        }
        if (list.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.NotificationsActive,
                    title = "You're all caught up",
                    description = "Upcoming EMIs, recurring due bills, 80%/100% budget alerts, and statement import results will appear here."
                )
            }
        } else {
            items(list, key = { it.id }) { n ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (n.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    ),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth().clickable {
                        onMarkRead(n.id)
                        if (n.actionRoute.isNotBlank()) onNavigate(n.actionRoute)
                    }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(n.title, style = MaterialTheme.typography.titleMedium)
                        Text(n.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!n.read) {
                            Text("Tap to open & mark read", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FamilyAccessScreen(
    workspace: Workspace?,
    members: List<WorkspaceMember>,
    auditLogs: List<AuditLog>,
    onInviteMember: (String, String, WorkspaceRole, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onUpdateMember: (String, WorkspaceRole, String, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onRemoveMember: (WorkspaceMember) -> Unit
) {
    val finColors = LocalFinancialColors.current
    var showInvite by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Family Access & Roles",
                subtitle = "Granular per-module permissions • Bank statements stay private by default",
                actionLabel = "+ Invite Family",
                onAction = { showInvite = true }
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(Icons.Default.Security, contentDescription = "Privacy")
                    Text(
                        "Workspace: ${workspace?.name ?: "Personal"} • Owner-only statements enforced in Firestore security rules unless explicitly shared.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (members.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.GroupAdd,
                    title = "No family members invited",
                    description = "Invite a spouse or family member with Read-Only, Editor, or Admin permissions per module.",
                    actionLabel = "Invite Family Member",
                    onAction = { showInvite = true }
                )
            }
        } else {
            items(members, key = { it.id }) { member ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, finColors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.displayName.ifBlank { member.invitedEmail }, style = MaterialTheme.typography.titleMedium)
                                Text("${member.invitedEmail} • ${member.role} (${member.status})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { onRemoveMember(member) }) { Text("Revoke") }
                        }
                        val perms = buildList {
                            if (member.canViewAccounts) add("Accounts")
                            if (member.canEditTransactions) add("Edit Tx")
                            if (member.canViewLoans) add("Loans")
                            if (member.canViewBudgets) add("Budgets")
                            if (member.canViewSavings) add("Savings")
                            if (member.canViewReports) add("Reports")
                            if (member.canViewStatements) add("Statements")
                        }.joinToString(" • ")
                        Text("Permissions: $perms", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Recent Immutable Audit Log", subtitle = "Tracks account, permission & ledger actions")
        }
        items(auditLogs.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(15), key = { it.id }) { log ->
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(log.action, style = MaterialTheme.typography.labelLarge)
                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showInvite) {
        var email by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(WorkspaceRole.VIEWER) }
        var pAcc by remember { mutableStateOf(true) }
        var pEdit by remember { mutableStateOf(false) }
        var pLoans by remember { mutableStateOf(true) }
        var pBudgets by remember { mutableStateOf(true) }
        var pSavings by remember { mutableStateOf(true) }
        var pReports by remember { mutableStateOf(true) }
        var pStmt by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showInvite = false },
            title = { Text("Invite Family Member") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Google Account Email") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(WorkspaceRole.VIEWER, WorkspaceRole.EDITOR, WorkspaceRole.ADMIN).forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
                        }
                    }
                    PermissionCheck("View Accounts", pAcc) { pAcc = it }
                    PermissionCheck("Edit Transactions", pEdit && role != WorkspaceRole.VIEWER) { pEdit = it }
                    PermissionCheck("View Loans", pLoans) { pLoans = it }
                    PermissionCheck("View Budgets", pBudgets) { pBudgets = it }
                    PermissionCheck("View Savings", pSavings) { pSavings = it }
                    PermissionCheck("View Reports", pReports) { pReports = it }
                    PermissionCheck("View Raw Bank Statements", pStmt) { pStmt = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onInviteMember(email, name, role, pAcc, pEdit, pLoans, pBudgets, pSavings, pReports, pStmt)
                    showInvite = false
                }) { Text("Send Invite") }
            },
            dismissButton = { TextButton(onClick = { showInvite = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PermissionCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SettingsScreen(
    profile: UserProfile?,
    workspace: Workspace?,
    categories: List<CategoryRule>,
    reconciliationRuns: List<ReconciliationRun>,
    emailQueueCount: Int = 0,
    onSaveSettings: (
        displayName: String,
        workspaceName: String,
        autoApproveEnabled: Boolean,
        autoApproveThreshold: Long,
        familySharingEnabled: Boolean,
        inAppNotif: Boolean,
        emailNotif: Boolean,
        quietStart: Long,
        quietEnd: Long,
        aiConsent: Boolean
    ) -> Unit,
    onAddCategoryRule: (String, String, String, String) -> Unit,
    onExportAll: (Uri, String, String) -> Unit,
    onDeleteAccountData: () -> Unit,
    onSignOut: () -> Unit
) {
    val finColors = LocalFinancialColors.current
    var displayName by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "Shivam") }
    var workspaceName by remember(workspace?.name) { mutableStateOf(workspace?.name ?: "Shivam's Ledger") }
    var autoApprove by remember(workspace?.autoApproveEnabled) { mutableStateOf(workspace?.autoApproveEnabled ?: true) }
    var threshold by remember(workspace?.autoApproveThreshold) { mutableFloatStateOf((workspace?.autoApproveThreshold ?: 95L).toFloat()) }
    var familySharing by remember(workspace?.familySharingEnabled) { mutableStateOf(workspace?.familySharingEnabled ?: false) }
    var inAppNotif by remember(profile?.inAppNotificationsEnabled) { mutableStateOf(profile?.inAppNotificationsEnabled ?: true) }
    var emailNotif by remember(profile?.emailNotificationsEnabled) { mutableStateOf(profile?.emailNotificationsEnabled ?: false) }
    var aiConsent by remember(profile?.aiConsentGranted) { mutableStateOf(profile?.aiConsentGranted ?: false) }

    var newCat by remember { mutableStateOf("") }
    var newKeyword by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val csvAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) onExportAll(uri, "CSV", "Full Shivam Ledger Export")
    }
    val xlsxAll = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri ->
        if (uri != null) onExportAll(uri, "XLSX", "Full Shivam Ledger Export")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(title = "Settings & Workspace Preferences", subtitle = "INR (₹) • Asia/Kolkata • DD MMM YYYY • Apr–Mar FY")
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, finColors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = workspaceName, onValueChange = { workspaceName = it }, label = { Text("Workspace Name") }, modifier = Modifier.fillMaxWidth())
                    Text("Signed in: ${profile?.email.orEmpty()} • Online-First (Firestore Server Confirmed)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Statement Auto-Approve", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = autoApprove, onCheckedChange = { autoApprove = it })
                    }
                    Text("Confidence Threshold: ${threshold.toInt()}% (default 95%)", style = MaterialTheme.typography.bodySmall)
                    Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 50f..100f)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("In-App & Local WorkManager Alerts", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = inAppNotif, onCheckedChange = { inAppNotif = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Queue Email Reminders (Future SMTP)", style = MaterialTheme.typography.bodyMedium)
                            Text("Email delivery not active yet • $emailQueueCount PENDING_BACKEND", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = emailNotif, onCheckedChange = { emailNotif = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Allow Gemini AI Statement Assist", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = aiConsent, onCheckedChange = { aiConsent = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Family Workspace Sharing", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = familySharing, onCheckedChange = { familySharing = it })
                    }

                    Button(
                        onClick = {
                            onSaveSettings(
                                displayName, workspaceName, autoApprove, threshold.toLong(),
                                familySharing, inAppNotif, emailNotif, 22L, 7L, aiConsent
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_settings_button")
                    ) { Text("Save Settings") }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, finColors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Custom Merchant Categorization Rules (${categories.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = newCat, onValueChange = { newCat = it }, label = { Text("Category Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newKeyword, onValueChange = { newKeyword = it }, label = { Text("Merchant Keyword (e.g. ZEPTO)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(
                        onClick = {
                            if (newCat.isNotBlank()) {
                                onAddCategoryRule(newCat, "", "EXPENSE", newKeyword)
                                newCat = ""
                                newKeyword = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add Merchant Rule") }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Build, Free-Tier & Manual Firebase Notes", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "• Export ZIP source project via AI Studio and run ./gradlew assembleDebug + adb install for physical-device installation.\n" +
                            "• Uses named Cloud Firestore DB with memory-only caching (Spark free-tier friendly).\n" +
                            "• Manual Firebase Console setup is required for Phone OTP, Email/Password Auth, asia-south1 residency checks, Cloud Storage archival, and optional Blaze Cloud Functions + SMTP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { csvAll.launch("shivam_ledger_backup.csv") }, modifier = Modifier.weight(1f)) {
                    Text("Export Full CSV")
                }
                OutlinedButton(onClick = { xlsxAll.launch("shivam_ledger_backup.xlsx") }, modifier = Modifier.weight(1f)) {
                    Text("Export Full XLSX")
                }
            }
        }

        if (reconciliationRuns.isNotEmpty()) {
            item {
                Text("Ledger Audit Runs: ${reconciliationRuns.size} recorded", style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.weight(1f).testTag("sign_out_button")
                ) { Text("Sign Out") }
                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f).testTag("delete_account_button")
                ) { Text("Delete Account Data") }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Personal Ledger Data?") },
            text = { Text("This permanently deletes your personal accounts, transactions, loans, budgets, and settings from Cloud Firestore.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccountData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Confirm Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}
