package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ProfileEntity
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private data class ChatConversationItem(
    val id: String,
    val title: String,
    val type: String,
    val members: List<String>,
    val lastMessage: String,
    val updatedAt: Long
)

private data class ChatUserItem(
    val id: String,
    val username: String,
    val fullName: String,
    val role: String,
    val isActive: Boolean
)

private data class ChatMessageItem(
    val id: String,
    val senderUid: String,
    val senderName: String,
    val body: String,
    val createdAt: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: MainViewModel,
    firestore: FirebaseFirestore
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val uid = currentUser?.id.orEmpty()
    var chatUsers by remember { mutableStateOf<List<ChatUserItem>>(emptyList()) }
    var tenantId by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var conversations by remember { mutableStateOf<List<ChatConversationItem>>(emptyList()) }
    var messages by remember { mutableStateOf<List<ChatMessageItem>>(emptyList()) }
    var selectedConversation by remember { mutableStateOf<ChatConversationItem?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }
    var messageText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(uid, firestore) {
        if (uid.isBlank()) return@LaunchedEffect
        val authUser = FirebaseAuth.getInstance().currentUser ?: return@LaunchedEffect
        val resolvedTenantId = authUser.getIdToken(false).await().claims["tenantId"] as? String ?: uid
        tenantId = resolvedTenantId
        val registration = firestore.collection("profiles")
            .whereEqualTo("ownerUid", resolvedTenantId)
            .addSnapshotListener { snapshot, error ->
                if (error == null) {
                    chatUsers = snapshot?.documents.orEmpty().map { doc ->
                        ChatUserItem(
                            id = doc.id,
                            username = doc.getString("username").orEmpty(),
                            fullName = doc.getString("fullName").orEmpty(),
                            role = doc.getString("role").orEmpty(),
                            isActive = doc.getBoolean("isActive") == true
                        )
                    }.filter { it.isActive }
                } else {
                    createError = "تعذر تحميل قائمة المستخدمين: ${error.localizedMessage.orEmpty()}"
                }
            }
        try {
            awaitCancellation()
        } finally {
            registration.remove()
        }
    }

    DisposableEffect(uid, tenantId, firestore) {
        if (uid.isBlank() || tenantId.isBlank()) return@DisposableEffect onDispose { }
        val registration: ListenerRegistration = firestore.collection("chat_conversations")
            .whereEqualTo("ownerUid", tenantId)
            .whereArrayContains("members", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    createError = "تعذر تحميل المحادثات: ${error.localizedMessage.orEmpty()}"
                    return@addSnapshotListener
                }
                conversations = snapshot?.documents.orEmpty().map { doc ->
                    ChatConversationItem(
                        id = doc.id,
                        title = doc.getString("title").orEmpty(),
                        type = doc.getString("type").orEmpty(),
                        members = (doc.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty(),
                        lastMessage = doc.getString("lastMessage").orEmpty(),
                        updatedAt = doc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    )
                }.sortedByDescending { it.updatedAt }
            }
        onDispose { registration.remove() }
    }

    DisposableEffect(selectedConversation?.id, uid, firestore) {
        val conversationId = selectedConversation?.id
        if (conversationId.isNullOrBlank() || uid.isBlank()) return@DisposableEffect onDispose { }
        val registration = firestore.collection("chat_conversations")
            .document(conversationId)
            .collection("messages")
            .orderBy("createdAt")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    createError = "تعذر تحميل الرسائل: ${error.localizedMessage.orEmpty()}"
                    return@addSnapshotListener
                }
                messages = snapshot?.documents.orEmpty().map { doc ->
                    ChatMessageItem(
                        id = doc.id,
                        senderUid = doc.getString("senderUid").orEmpty(),
                        senderName = doc.getString("senderName").orEmpty(),
                        body = doc.getString("body").orEmpty(),
                        createdAt = doc.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                    )
                }
            }
        onDispose { registration.remove() }
    }

    fun createConversation(type: String, title: String, selectedIds: List<String>) {
        scope.launch {
            busy = true
            createError = null
            try {
                val user = FirebaseAuth.getInstance().currentUser
                    ?: error("يجب تسجيل الدخول أولاً")
                val resolvedTenantId = user.getIdToken(false).await().claims["tenantId"] as? String ?: uid
                val members = (selectedIds + uid).distinct()
                if (type == "private") {
                    val existing = conversations.firstOrNull {
                        it.type == "private" && it.members.toSet() == members.toSet()
                    }
                    if (existing != null) {
                        selectedConversation = existing
                        messages = emptyList()
                        showCreateDialog = false
                        return@launch
                    }
                }
                val doc = firestore.collection("chat_conversations").document()
                val finalTitle = if (type == "private") {
                    chatUsers.firstOrNull { it.id == selectedIds.firstOrNull() }?.fullName ?: "محادثة خاصة"
                } else title.trim()
                require(finalTitle.isNotBlank()) { "اكتب اسم المجموعة" }
                doc.set(
                    mapOf(
                        "ownerUid" to resolvedTenantId,
                        "title" to finalTitle,
                        "type" to type,
                        "members" to members,
                        "createdBy" to uid,
                        "createdByName" to (currentUser?.fullName ?: ""),
                        "lastMessage" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                selectedConversation = ChatConversationItem(doc.id, finalTitle, type, members, "", System.currentTimeMillis())
                messages = emptyList()
                showCreateDialog = false
            } catch (error: Exception) {
                createError = error.message ?: "تعذر إنشاء المحادثة"
            } finally {
                busy = false
            }
        }
    }

    fun sendMessage() {
        val conversation = selectedConversation ?: return
        val body = messageText.trim()
        if (body.isBlank() || busy) return
        scope.launch {
            busy = true
            try {
                val conversationRef = firestore.collection("chat_conversations").document(conversation.id)
                val messageRef = conversationRef.collection("messages").document()
                val batch = firestore.batch()
                batch.set(
                    messageRef,
                    mapOf(
                        "ownerUid" to tenantId,
                        "conversationId" to conversation.id,
                        "senderUid" to uid,
                        "senderName" to (currentUser?.fullName ?: ""),
                        "body" to body,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    conversationRef,
                    mapOf(
                        "lastMessage" to body.take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
                messageText = ""
            } catch (error: Exception) {
                createError = error.message ?: "تعذر إرسال الرسالة"
            } finally {
                busy = false
            }
        }
    }

    val selectedTitle = selectedConversation?.let { conversation ->
        if (conversation.type == "private") {
            chatUsers.firstOrNull { it.id in conversation.members && it.id != uid }?.fullName ?: conversation.title
        } else conversation.title
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(selectedTitle ?: "المحادثات") },
                navigationIcon = {
                    if (selectedConversation != null) {
                        IconButton(onClick = { selectedConversation = null; messages = emptyList() }) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع")
                        }
                    }
                },
                actions = {
                    if (selectedConversation == null) {
                        IconButton(onClick = { createError = null; showCreateDialog = true }) {
                            Icon(Icons.Filled.GroupAdd, contentDescription = "إنشاء محادثة")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (selectedConversation != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("اكتب رسالة...") },
                        maxLines = 4
                    )
                    IconButton(onClick = { sendMessage() }, enabled = messageText.isNotBlank() && !busy) {
                        Icon(Icons.Filled.Send, contentDescription = "إرسال")
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            createError?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
            }
            if (selectedConversation == null) {
                if (conversations.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(12.dp))
                        Text("لا توجد محادثات بعد", style = MaterialTheme.typography.titleMedium)
                        Text("أنشئ محادثة خاصة أو مجموعة وابدأ التواصل مع المستخدمين.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { showCreateDialog = true }, modifier = Modifier.padding(top = 14.dp)) {
                            Text("إنشاء محادثة")
                        }
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(conversations, key = { it.id }) { conversation ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { selectedConversation = conversation },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val conversationTitle = if (conversation.type == "private") {
                                        chatUsers.firstOrNull { it.id in conversation.members && it.id != uid }?.fullName ?: conversation.title
                                    } else conversation.title
                                    Text(conversationTitle, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                        AssistChip(onClick = {}, label = { Text(if (conversation.type == "group") "مجموعة" else "خاص") })
                                    }
                                    Text(conversation.lastMessage.ifBlank { "ابدأ المحادثة" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        val mine = message.senderUid == uid
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.widthIn(max = 320.dp)
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    if (!mine) Text(message.senderName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(message.body)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var type by remember { mutableStateOf("private") }
        var title by remember { mutableStateOf("") }
        val selectedIds = remember { mutableStateListOf<String>() }
        val selectableProfiles = chatUsers.filter { it.id != uid && it.role != "admin" }
        AlertDialog(
            onDismissRequest = { if (!busy) showCreateDialog = false },
            title = { Text("إنشاء محادثة جديدة") },
            text = {
                Column(
                    Modifier.heightIn(max = 480.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = type == "private", onClick = { type = "private"; selectedIds.clear() })
                        Text("خاصة بين شخصين")
                        Spacer(Modifier.width(12.dp))
                        RadioButton(selected = type == "group", onClick = { type = "group"; selectedIds.clear() })
                        Text("مجموعة")
                    }
                    if (type == "group") {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("اسم المجموعة") }, singleLine = true)
                        Text("اختر أعضاء المجموعة")
                    } else {
                        Text("اختر المستخدم الذي تريد مراسلته")
                    }
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(selectableProfiles, key = { it.id }) { profile ->
                            val checked = profile.id in selectedIds
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    if (type == "private") {
                                        selectedIds.clear()
                                        selectedIds.add(profile.id)
                                    } else if (checked) selectedIds.remove(profile.id) else selectedIds.add(profile.id)
                                }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked, onCheckedChange = { value ->
                                    if (type == "private") {
                                        selectedIds.clear()
                                        if (value) selectedIds.add(profile.id)
                                    } else if (value) selectedIds.add(profile.id) else selectedIds.remove(profile.id)
                                })
                                Column {
                                    Text(profile.fullName)
                                    Text(profile.username, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    if (selectedIds.isEmpty()) Text("يجب اختيار مستخدم واحد على الأقل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(
                    onClick = { createConversation(type, title, selectedIds.toList()) },
                    enabled = selectedIds.isNotEmpty() && !busy && (type != "group" || title.isNotBlank())
                ) { Text(if (busy) "جارٍ الإنشاء..." else "إنشاء") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }, enabled = !busy) { Text("إلغاء") } }
        )
    }
}
