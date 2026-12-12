package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.*
import com.example.ui.components.EmptyStateCard
import com.example.ui.viewmodel.MainViewModel
import com.example.export.ReportTableData
import com.example.export.OfficialAssetsHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.util.SecurityUtils

@Composable
fun AidProgramsScreen(
    viewModel: MainViewModel,
    canManageAid: Boolean,
    onOpenProgram: (String) -> Unit,
    onCloudSync: (() -> Unit)? = null
) {
    val programs by viewModel.aidPrograms.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (programs.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.VolunteerActivism,
                        title = "لا توجد برامج مساعدات حالياً",
                        description = "أضف برنامج مساعدة جديداً لتحديد المستفيدين وتوزيع الإعانات"
                    )
                }
            }
            items(programs, key = { it.id }) { prog ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenProgram(prog.id) }
                        .testTag("aid_program_card_${prog.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(prog.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            AssistChip(onClick = {}, label = { Text(prog.aidType) })
                        }
                        Text("الجهة المانحة: ${prog.donorName.ifBlank { "غير محدد" }}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "تاريخ التوزيع: ${prog.distributionDate} • الوحدة: ${prog.unitLabel} (${prog.defaultQuantity})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        if (canManageAid) {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = "إضافة مساعدة") },
                text = { Text("برنامج مساعدة جديد") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("add_aid_program_fab")
            )
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var aidType by remember { mutableStateOf("سلة غذائية") }
        var donor by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(SecurityUtils.todayDate()) }
        var unit by remember { mutableStateOf("سلة") }
        var qty by remember { mutableStateOf("1") }
        var amount by remember { mutableStateOf("0") }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("إضافة برنامج مساعدة وإعانة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم المساعدة *") }, singleLine = true)
                    OutlinedTextField(value = aidType, onValueChange = { aidType = it }, label = { Text("النوع (غذائية، نقدية، صحية...)") }, singleLine = true)
                    OutlinedTextField(value = donor, onValueChange = { donor = it }, label = { Text("الجهة المانحة") }, singleLine = true)
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("تاريخ التوزيع") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("الوحدة") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("الكمية") }, singleLine = true, modifier = Modifier.weight(0.7f))
                        OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("المبلغ") }, singleLine = true, modifier = Modifier.weight(0.8f))
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newProgramId = SecurityUtils.newUuid()
                        viewModel.saveAidProgram(
                            AidProgramEntity(
                                id = newProgramId,
                                name = name,
                                aidType = aidType,
                                donorName = donor,
                                distributionDate = date,
                                unitLabel = unit,
                                defaultQuantity = qty.toDoubleOrNull() ?: 1.0,
                                defaultAmount = amount.toDoubleOrNull() ?: 0.0,
                                notes = notes
                            )
                        ) {
                            showCreateDialog = false
                            onCloudSync?.invoke()
                            onOpenProgram(newProgramId)
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("حفظ البرنامج") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("إلغاء") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AidDetailScreen(
    programId: String,
    viewModel: MainViewModel,
    canManageAid: Boolean,
    onOpenDelivery: (String) -> Unit = {},
    onCloudSync: (() -> Unit)? = null
) {
    val programs by viewModel.aidPrograms.collectAsStateWithLifecycle()
    val program = programs.firstOrNull { it.id == programId }
    val beneficiaries by viewModel.repo.observeProgramBeneficiaries(programId).collectAsStateWithLifecycle(initialValue = emptyList())
    val distributions by viewModel.repo.observeProgramDistributions(programId).collectAsStateWithLifecycle(initialValue = emptyList())
    val people by viewModel.repo.peopleFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val peopleMap = remember(people) { people.associateBy { it.id } }
    val distByPerson = remember(distributions) { distributions.associateBy { it.personId } }
    var showAddBeneficiariesDialog by remember { mutableStateOf(false) }
    var autoOpenedBeneficiaryPicker by remember(programId) { mutableStateOf(false) }
    LaunchedEffect(programId, beneficiaries.size, canManageAid) {
        if (canManageAid && beneficiaries.isEmpty() && !autoOpenedBeneficiaryPicker) {
            showAddBeneficiariesDialog = true
            autoOpenedBeneficiaryPicker = true
        }
    }

    if (program == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(program.name, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text("النوع: ${program.aidType} • الجهة المانحة: ${program.donorName.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "المستفيدون: ${beneficiaries.size} • استلم: ${distributions.count { it.receivedStatus == "استلم" || it.receivedStatus == "تم الاستلام" }} • لم يستلم: ${distributions.count { it.receivedStatus == "لم يستلم" }} • غير مؤهل: ${distributions.count { it.receivedStatus == "غير مؤهل" }}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (canManageAid) {
                        Button(
                            onClick = { showAddBeneficiariesDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("select_beneficiaries_button")
                        ) {
                            Icon(Icons.Filled.GroupAdd, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("اختيار وإضافة مستفيدين")
                        }
                    }
                    Button(
                        onClick = { onOpenDelivery(program.id) },
                        modifier = Modifier.fillMaxWidth().testTag("open_aid_delivery_button")
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("فتح صفحة التسليم ومسح البطاقات")
                    }
                }
            }
        }

        item {
            Text("كشف المستفيدين وتسجيل التوزيع", style = MaterialTheme.typography.titleMedium)
        }

        if (beneficiaries.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Group,
                    title = "لا يوجد مستفيدون مضافون بعد",
                    description = "اضغط على اختيار وإضافة مستفيدين لبدء التوزيع"
                )
            }
        }

        items(beneficiaries, key = { it.id }) { ben ->
            val person = peopleMap[ben.personId]
            val existingDist = distByPerson[ben.personId]
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(person?.fullName ?: "مواطن", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "التعريف: ${person?.citizenCode ?: ""} • الكمية: ${ben.allocatedQuantity} ${program.unitLabel}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (existingDist != null) {
                            Text(
                                "تم التسليم بواسطة: ${existingDist.responsibleEmployeeName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (existingDist != null) {
                        AssistChip(
                            onClick = {},
                            label = { Text(existingDist.receivedStatus) },
                            leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    } else {
                        OutlinedButton(
                            onClick = { onOpenDelivery(program.id) },
                            modifier = Modifier.testTag("deliver_aid_${ben.personId}")
                        ) {
                            Text("مسح البطاقة")
                        }
                    }
                }
            }
        }
    }

    if (showAddBeneficiariesDialog) {
        val existingBenIds = beneficiaries.map { it.personId }.toSet()
        val allCandidates = people.filter { it.id !in existingBenIds }
        val neighborhoods by viewModel.repo.neighborhoodsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        val squares by viewModel.repo.squaresFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        val allDistributions by viewModel.repo.allDistributionsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        val selectedIds = remember { mutableStateMapOf<String, Boolean>() }
        var selectedNeighborhoodIds by remember { mutableStateOf(setOf<String>()) }
        var selectedSquareIds by remember { mutableStateOf(setOf<String>()) }
        var historyMode by remember { mutableStateOf("الكل") }
        var historyProgramId by remember { mutableStateOf("") }
        var historyDate by remember { mutableStateOf("") }
        var searchName by remember { mutableStateOf("") }
        var showLocationFilters by remember { mutableStateOf(true) }

        val lastByPerson = remember(allDistributions) {
            allDistributions.groupBy { it.personId }.mapValues { (_, rows) -> rows.maxByOrNull { it.receivedAt } }
        }
        val filteredCandidates = allCandidates.filter { citizen ->
            val locationMatch =
                (selectedNeighborhoodIds.isEmpty() || citizen.neighborhoodId in selectedNeighborhoodIds) &&
                (selectedSquareIds.isEmpty() || citizen.squareId in selectedSquareIds)
            val q = searchName.trim()
            val nameMatch = q.isBlank() || citizen.fullName.contains(q, true) ||
                citizen.citizenCode.contains(q, true) || citizen.nationalId.contains(q, true)
            val latest = lastByPerson[citizen.id]
            val latestReceived = latest?.receivedStatus == "استلم" || latest?.receivedStatus == "تم الاستلام"
            val historyMatch = when (historyMode) {
                "لم يستلم آخر مساعدة" -> latest == null || !latestReceived
                "استلم آخر مساعدة" -> latestReceived
                "لم يستلم أي مساعدة" -> latest == null
                "استلم برنامجاً محدداً" -> allDistributions.any { d ->
                    d.personId == citizen.id && d.programId == historyProgramId &&
                    (d.receivedStatus == "استلم" || d.receivedStatus == "تم الاستلام") &&
                    (historyDate.isBlank() || programs.firstOrNull { it.id == d.programId }?.distributionDate == historyDate)
                }
                "لم يستلم برنامجاً محدداً" -> historyProgramId.isNotBlank() && allDistributions.none { d ->
                    d.personId == citizen.id && d.programId == historyProgramId &&
                    (d.receivedStatus == "استلم" || d.receivedStatus == "تم الاستلام") &&
                    (historyDate.isBlank() || programs.firstOrNull { it.id == d.programId }?.distributionDate == historyDate)
                }
                else -> true
            }
            locationMatch && nameMatch && historyMatch
        }

        AlertDialog(
            onDismissRequest = { showAddBeneficiariesDialog = false },
            title = { Text("اختيار المستفيدين (${filteredCandidates.size} مطابق)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = searchName, onValueChange = { searchName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("بحث بالاسم أو رقم البطاقة أو الهوية") }, singleLine = true
                    )
                    TextButton(onClick = { showLocationFilters = !showLocationFilters }) {
                        Text(if (showLocationFilters) "إخفاء فلاتر الحارات والمربعات" else "اختيار الحارات والمربعات")
                    }
                    if (showLocationFilters) {
                        Text("حدد حارة أو أكثر", style = MaterialTheme.typography.titleSmall)
                        LazyColumn(Modifier.heightIn(max = 100.dp)) {
                            items(neighborhoods, key = { it.id }) { n ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(n.id in selectedNeighborhoodIds, onCheckedChange = { checked ->
                                        selectedNeighborhoodIds = if (checked) selectedNeighborhoodIds + n.id else selectedNeighborhoodIds - n.id
                                        if (!checked) selectedSquareIds = selectedSquareIds - squares.filter { it.neighborhoodId == n.id }.map { it.id }.toSet()
                                    })
                                    Text(n.name)
                                }
                            }
                        }
                        Text("حدد مربعاً أو أكثر", style = MaterialTheme.typography.titleSmall)
                        val visibleSquares = squares.filter { selectedNeighborhoodIds.isEmpty() || it.neighborhoodId in selectedNeighborhoodIds }
                        LazyColumn(Modifier.heightIn(max = 100.dp)) {
                            items(visibleSquares, key = { it.id }) { s ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(s.id in selectedSquareIds, onCheckedChange = { checked ->
                                        selectedSquareIds = if (checked) selectedSquareIds + s.id else selectedSquareIds - s.id
                                    })
                                    Text("${neighborhoods.firstOrNull { it.id == s.neighborhoodId }?.name.orEmpty()} • ${s.name}")
                                }
                            }
                        }
                    }
                    Divider()
                    Text("الاختيار حسب سجل المساعدات", style = MaterialTheme.typography.titleSmall)
                    listOf("الكل", "لم يستلم آخر مساعدة", "استلم آخر مساعدة", "لم يستلم أي مساعدة", "استلم برنامجاً محدداً", "لم يستلم برنامجاً محدداً").forEach { mode ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = historyMode == mode, onClick = { historyMode = mode })
                            Text(mode, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (historyMode == "استلم برنامجاً محدداً" || historyMode == "لم يستلم برنامجاً محدداً") {
                        var expanded by remember { mutableStateOf(false) }
                        val chosen = programs.firstOrNull { it.id == historyProgramId }
                        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                            OutlinedTextField(
                                value = chosen?.name.orEmpty(), onValueChange = {}, readOnly = true,
                                label = { Text("برنامج المساعدة") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                programs.forEach { aidProgram ->
                                    DropdownMenuItem(
                                        text = { Text("${aidProgram.name} • ${aidProgram.distributionDate}") },
                                        onClick = { historyProgramId = aidProgram.id; expanded = false }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = historyDate, onValueChange = { historyDate = it },
                            label = { Text("تاريخ البرنامج اختياري (كما هو مسجل)") }, singleLine = true
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("المطابقون: ${filteredCandidates.size}")
                        TextButton(onClick = { filteredCandidates.forEach { selectedIds[it.id] = true } }) { Text("تحديد النتائج") }
                    }
                    LazyColumn(Modifier.heightIn(max = 190.dp)) {
                        items(filteredCandidates, key = { it.id }) { citizen ->
                            val checked = selectedIds[citizen.id] == true
                            Row(
                                Modifier.fillMaxWidth().clickable { selectedIds[citizen.id] = !checked }.padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked, onCheckedChange = { selectedIds[citizen.id] = it })
                                Column(Modifier.weight(1f)) {
                                    Text(citizen.fullName)
                                    Text("${citizen.citizenCode} • ${neighborhoods.firstOrNull { it.id == citizen.neighborhoodId }?.name.orEmpty()} / ${squares.firstOrNull { it.id == citizen.squareId }?.name.orEmpty()}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val picked = selectedIds.filterValues { it }.keys.filter { id -> filteredCandidates.any { it.id == id } }
                        if (picked.isNotEmpty()) {
                            viewModel.addBeneficiaries(program.id, picked, program.defaultQuantity, program.defaultAmount)
                            onCloudSync?.invoke()
                        }
                        showAddBeneficiariesDialog = false
                    },
                    enabled = selectedIds.any { it.value && filteredCandidates.any { citizen -> citizen.id == it.key } }
                ) { Text("اعتماد المختارين") }
            },
            dismissButton = { TextButton(onClick = { showAddBeneficiariesDialog = false }) { Text("إغلاق") } }
        )
    }
}


@Composable
private fun AidCameraScannerDialog(
    onCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                .build()
        )
    }
    val handled = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(lifecycleOwner, previewView) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy ->
                    processCameraBarcode(proxy, scanner) { value ->
                        if (handled.compareAndSet(false, true)) onCode(value)
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (_: Exception) { }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            try { ProcessCameraProvider.getInstance(context).get().unbindAll() } catch (_: Exception) { }
            scanner.close()
            executor.shutdown()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مسح بطاقة المواطن") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxWidth().height(320.dp)
                )
                Text("وجّه الكاميرا إلى رمز QR أو الباركود. ستُقرأ البطاقة تلقائياً.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

private fun processCameraBarcode(
    proxy: ImageProxy,
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    onCode: (String) -> Unit
) {
    val mediaImage = proxy.image
    if (mediaImage == null) {
        proxy.close()
        return
    }
    val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
    scanner.process(image)
        .addOnSuccessListener { codes ->
            codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.let(onCode)
        }
        .addOnCompleteListener { proxy.close() }
}

@Composable
fun AidDeliveryScreen(
    programId: String,
    viewModel: MainViewModel
) {
    val programs by viewModel.aidPrograms.collectAsStateWithLifecycle()
    val program = programs.firstOrNull { it.id == programId }
    val beneficiaries by viewModel.repo.observeProgramBeneficiaries(programId).collectAsStateWithLifecycle(initialValue = emptyList())
    val distributions by viewModel.repo.observeProgramDistributions(programId).collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val people by viewModel.repo.peopleFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val peopleById = remember(people) { people.associateBy { it.id } }
    var scanValue by remember { mutableStateOf("") }
    var person by remember { mutableStateOf<PersonEntity?>(null) }
    var scannedCardStatus by remember { mutableStateOf("لم يتم التحقق من حالة البطاقة بعد") }

    LaunchedEffect(person?.id) {
        if (person != null) listState.animateScrollToItem(2)
    }

    var selectedStatus by remember { mutableStateOf("استلم") }
    var notes by remember { mutableStateOf("") }
    var scanMessage by remember { mutableStateOf("امسح رمز QR أو الباركود الموجود على بطاقة المواطن") }
    var scanning by remember { mutableStateOf(false) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    var showCameraScanner by remember { mutableStateOf(false) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCameraScanner = true
        else scanMessage = "يلزم السماح باستخدام الكاميرا لمسح البطاقة"
    }
    val beneficiaryByPerson = remember(beneficiaries) { beneficiaries.associateBy { it.personId } }
    val existingByPerson = remember(distributions) { distributions.associateBy { it.personId } }

    fun lookupCitizen(rawValue: String = scanValue) {
        val token = rawValue.trim()
        if (token.isBlank() || scanning) return
        scope.launch {
            scanning = true
            person = null
            scannedCardStatus = "جارٍ التحقق من حالة البطاقة..."
            savedMessage = null
            scanMessage = "جارٍ البحث عن المواطن..."
            try {
                val found = withContext(Dispatchers.IO) { viewModel.localDb.personDao().findById(token) }
                if (found == null || found.isDeleted) {
                    scannedCardStatus = "تعذر التحقق: لم يتم العثور على المواطن"
                    scanMessage = "لم يتم العثور على المواطن بهذا الرمز في قاعدة بيانات الجهاز"
                } else {
                    val latestCard = withContext(Dispatchers.IO) {
                        viewModel.localDb.citizenCardDao().getForPersonOnce(found.id).firstOrNull()
                    }
                    scannedCardStatus = when {
                        latestCard == null -> "لا يوجد سجل بطاقة تعريفية لهذا المواطن"
                        latestCard.status == "ACTIVE" && latestCard.expiryDate <= System.currentTimeMillis() -> "حالة البطاقة: منتهية الصلاحية"
                        latestCard.status == "ACTIVE" -> "حالة البطاقة: سارية"
                        latestCard.status == "DISABLED" -> "حالة البطاقة: معطلة"
                        latestCard.status == "CANCELLED" -> "حالة البطاقة: ملغاة نهائياً"
                        latestCard.status == "EXPIRED" -> "حالة البطاقة: منتهية الصلاحية"
                        else -> "حالة البطاقة: غير معروفة"
                    }
                    person = found
                    val old = existingByPerson[found.id]
                    val isBeneficiary = beneficiaryByPerson.containsKey(found.id)
                    selectedStatus = when (old?.receivedStatus) {
                        "لم يستلم", "غير مؤهل" -> old.receivedStatus
                        "تم الاستلام", "استلم" -> "استلم"
                        else -> if (isBeneficiary) "استلم" else "غير مؤهل"
                    }
                    if (!isBeneficiary && selectedStatus != "غير مؤهل") selectedStatus = "غير مؤهل"
                    notes = old?.notes.orEmpty()
                    scanMessage = when {
                        old != null -> "سبق تسجيل حالة لهذا المواطن؛ يمكنك تحديثها"
                        isBeneficiary -> "تم العثور على المواطن وهو ضمن قائمة المستفيدين"
                        else -> "تم العثور على المواطن لكنه غير مدرج ضمن المستفيدين؛ يمكنك تسجيله كغير مؤهل مع الملاحظات"
                    }
                }
            } catch (e: Exception) {
                scanMessage = "تعذر البحث: ${e.localizedMessage ?: "خطأ غير معروف"}"
            } finally {
                scanning = false
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scanMessage = "جارٍ قراءة الرمز من الصورة..."
            try {
                val image = InputImage.fromFilePath(context, uri)
                val imageScanner = BarcodeScanning.getClient(
                    BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
                )
                imageScanner.process(image)
                    .addOnSuccessListener { codes ->
                        val value = codes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                        if (value.isNullOrBlank()) scanMessage = "لم يتم العثور على QR أو باركود في الصورة"
                        else {
                            scanValue = value
                            lookupCitizen(value)
                        }
                        imageScanner.close()
                    }
                    .addOnFailureListener {
                        scanMessage = "تعذرت قراءة الرمز من الصورة"
                        imageScanner.close()
                    }
            } catch (_: Exception) {
                scanMessage = "تعذر فتح الصورة المحددة"
            }
        }
    }

    if (showCameraScanner) {
        AidCameraScannerDialog(
            onCode = { value ->
                showCameraScanner = false
                scanValue = value
                lookupCitizen(value)
            },
            onDismiss = { showCameraScanner = false }
        )
    }

    if (program == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("تسليم المساعدة", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text(program.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("امسح بطاقة كل مواطن لتسجيل نتيجة التسليم لهذا البرنامج.")
                }
            }
        }
        item {
            OutlinedTextField(
                value = scanValue,
                onValueChange = { incoming ->
                    if (incoming.contains('\n') || incoming.contains('\r')) {
                        scanValue = incoming.trim()
                        lookupCitizen(incoming.trim())
                    } else {
                        scanValue = incoming
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("aid_delivery_scan_input"),
                label = { Text("رمز البطاقة") },
                placeholder = { Text("وجّه القارئ إلى QR أو الباركود") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { lookupCitizen() })
            )
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        showCameraScanner = true
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("مسح البطاقة بالكاميرا")
            }
            OutlinedButton(
                onClick = { galleryLauncher.launch("image/*") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Image, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("قراءة الرمز من صورة")
            }
            if (scanValue.isNotBlank()) {
                TextButton(onClick = { lookupCitizen() }, enabled = !scanning) { Text("بحث بالرمز المكتوب") }
            }
            Text(scanMessage, modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.secondary)
        }
        if (person != null) {
            val citizen = person!!
            val beneficiary = beneficiaryByPerson[citizen.id]
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("بيانات المواطن", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(citizen.fullName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                        Text("رقم البطاقة: ${citizen.citizenCode}")
                        Text(scannedCardStatus, color = if (scannedCardStatus == "حالة البطاقة: سارية") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        Text("رقم الهوية: ${citizen.nationalId.ifBlank { "غير مسجل" }}")
                        if (beneficiary == null) {
                            Text(
                                "هذا المواطن غير مدرج في قائمة المستفيدين. يمكن تسجيله «غير مؤهل» فقط، مع توضيح السبب في الملاحظات.",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Divider()
                        Text("حالة التسليم", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        listOf("استلم", "لم يستلم", "غير مؤهل").forEach { option ->
                            val allowed = beneficiary != null || option == "غير مؤهل"
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable(enabled = allowed) { selectedStatus = option }
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selectedStatus == option,
                                    enabled = allowed,
                                    onCheckedChange = { checked -> if (checked && allowed) selectedStatus = option }
                                )
                                Text(
                                    option,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (allowed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            modifier = Modifier.fillMaxWidth().testTag("aid_delivery_notes"),
                            label = { Text("ملاحظات") },
                            placeholder = { Text("سبب عدم الاستلام أو عدم الأهلية أو أي ملاحظة") },
                            minLines = 2,
                            maxLines = 4
                        )
                        Button(
                            onClick = {
                                viewModel.saveAidDeliveryStatus(
                                    programId = program.id,
                                    personId = citizen.id,
                                    beneficiaryId = beneficiary?.id,
                                    qty = if (selectedStatus == "استلم") beneficiary?.allocatedQuantity ?: 0.0 else 0.0,
                                    amount = if (selectedStatus == "استلم") beneficiary?.allocatedAmount ?: 0.0 else 0.0,
                                    status = selectedStatus,
                                    notes = notes
                                ) {
                                    savedMessage = "تم حفظ حالة ${selectedStatus} للمواطن ${citizen.fullName}"
                                }
                            },
                            enabled = beneficiary != null || selectedStatus == "غير مؤهل",
                            modifier = Modifier.fillMaxWidth().testTag("save_aid_delivery_status")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("حفظ نتيجة التسليم")
                        }
                        savedMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        existingByPerson[citizen.id]?.let { old ->
                            Text("آخر تسجيل: ${old.receivedStatus} • ${old.responsibleEmployeeName}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item {
            Text("ملخص البرنامج", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val received = distributions.count { it.receivedStatus == "استلم" || it.receivedStatus == "تم الاستلام" }
            val notReceived = distributions.count { it.receivedStatus == "لم يستلم" }
            val ineligible = distributions.count { it.receivedStatus == "غير مؤهل" }
            Text("استلم: $received   •   لم يستلم: $notReceived   •   غير مؤهل: $ineligible")
            val receivedRows = distributions
                .filter { it.receivedStatus == "استلم" || it.receivedStatus == "تم الاستلام" }
                .sortedBy { it.receivedAt }
                .map { d ->
                    val citizen = peopleById[d.personId]
                    listOf(
                        citizen?.fullName ?: "مواطن غير موجود",
                        citizen?.citizenCode.orEmpty(),
                        SimpleDateFormat("yyyy/MM/dd HH:mm", Locale("ar")).format(Date(d.receivedAt)),
                        d.responsibleEmployeeName.ifBlank { "غير محدد" },
                        d.notes
                    )
                }
            val receivedReport = ReportTableData(
                title = "كشف المواطنين الذين استلموا المساعدة",
                subtitle = "${program.name} • عدد المستلمين: $received",
                headers = listOf("اسم المواطن", "رقم البطاقة", "تاريخ التسليم", "الموظف الذي سلّم", "ملاحظات"),
                rows = receivedRows
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    viewModel.exportReportPdf(receivedReport, true) { file ->
                        OfficialAssetsHelper.saveFileToPhone(context, file, "application/pdf")
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("export_received_aid_pdf")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("إصدار كشف المستلمين PDF")
            }
            OutlinedButton(
                onClick = {
                    viewModel.exportReportExcel(receivedReport, true) { file ->
                        OfficialAssetsHelper.saveFileToPhone(context, file, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("export_received_aid_excel")
            ) {
                Icon(Icons.Filled.TableView, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("تصدير الكشف Excel")
            }
        }
    }
}
