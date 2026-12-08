package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.PersonEntity
import com.example.ui.viewmodel.MainViewModel

@Composable
fun MissingCitizensScreen(viewModel: MainViewModel, onSelectCitizen: (String) -> Unit) {
    val people by viewModel.repo.peopleFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val missing = remember(people) {
        people.filter { p ->
            !p.isDeleted && (
                p.nationalId.isBlank() || p.phone.isBlank() || p.neighborhoodId.isBlank() ||
                p.squareId.isBlank() || p.occupation.isBlank() || p.photoLocalPath.isNullOrBlank()
            )
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("نواقص بيانات المواطنين", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("عدد السجلات التي تحتاج إلى استكمال: ${missing.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(missing, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().clickable { onSelectCitizen(p.id) }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(p.fullName, fontWeight = FontWeight.Bold)
                        val gaps = buildList {
                            if (p.nationalId.isBlank()) add("رقم الهوية")
                            if (p.phone.isBlank()) add("رقم الهاتف")
                            if (p.neighborhoodId.isBlank()) add("الحارة")
                            if (p.squareId.isBlank()) add("المربع")
                            if (p.occupation.isBlank()) add("الوظيفة")
                            if (p.photoLocalPath.isNullOrBlank()) add("الصورة الشخصية")
                        }
                        Text("البيانات الناقصة: ${gaps.joinToString("، ")}", style = MaterialTheme.typography.bodySmall)
                        Text("اضغط لفتح ملف المواطن واستكمال البيانات", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun CitizenDocumentPickerScreen(
    viewModel: MainViewModel,
    title: String,
    documentLabel: String,
    onSelectCitizen: (String) -> Unit
) {
    val people by viewModel.repo.peopleFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var query by remember { mutableStateOf("") }
    val filtered = remember(people, query) {
        people.filter { !it.isDeleted && (query.isBlank() || it.fullName.contains(query, true) || it.citizenCode.contains(query, true)) }
            .sortedBy { it.fullName }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("اختر المواطن لإصدار $documentLabel الخاصة به")
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("بحث بالاسم أو رقم المواطن") },
            leadingIcon = { Icon(Icons.Filled.PersonSearch, contentDescription = null) }
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().clickable { onSelectCitizen(p.id) }) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(p.fullName, fontWeight = FontWeight.Bold)
                            Text("رقم المواطن: ${p.citizenCode}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("إصدار", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
