package com.aura.phone.ui.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.aura.phone.R
import com.aura.phone.core.contacts.ContactAccountManager
import com.aura.phone.core.contacts.ContactAccountOption
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.EditableContactDraft
import com.aura.phone.core.contacts.EditableContactEmail
import com.aura.phone.core.contacts.EditableContactPhone
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.safeNavigationAndImePadding
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Full-screen monochrome contact editor overlay supporting create and in-place editing
 * across device, SIM, and synced accounts using ContactsContract batch operations.
 */
@Composable
fun ContactEditorOverlay(
    initialDraft: EditableContactDraft,
    contactsRepository: ContactsRepository,
    defaultAccountName: String = "",
    defaultAccountType: String = "",
    hasDefaultAccountChoice: Boolean = false,
    onSaved: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEditing = initialDraft.contactId != null

    var availableAccounts by remember { mutableStateOf<List<ContactAccountOption>>(emptyList()) }
    var selectedAccount by remember {
        mutableStateOf(
            ContactAccountOption(
                name = initialDraft.accountName,
                type = initialDraft.accountType,
                label = if (initialDraft.accountType.isBlank()) "Device only" else initialDraft.accountName
            )
        )
    }
    var showAccountPicker by remember { mutableStateOf(false) }

    LaunchedEffect(initialDraft.contactId, defaultAccountName, defaultAccountType, hasDefaultAccountChoice) {
        val loaded = withContext(Dispatchers.IO) {
            val base = ContactAccountManager.getAvailableAccounts(context)
            val options = if (isEditing) {
                ContactAccountManager.withExistingAccount(base, initialDraft.accountName, initialDraft.accountType)
            } else {
                base
            }
            val cloudDefault = ContactAccountManager.getSystemCloudDefaultAccount(context)
            val idx = if (isEditing) {
                options.indexOfFirst {
                    it.name == initialDraft.accountName && it.type == initialDraft.accountType
                }.coerceAtLeast(0)
            } else {
                ContactAccountManager.selectInitialAccountIndex(
                    accounts = options,
                    savedName = defaultAccountName,
                    savedType = defaultAccountType,
                    hasSavedChoice = hasDefaultAccountChoice,
                    cloudDefaultName = cloudDefault?.name,
                    cloudDefaultType = cloudDefault?.type
                )
            }
            options to options.getOrNull(idx)
        }
        availableAccounts = loaded.first
        loaded.second?.let { selectedAccount = it }
    }

    var prefix by remember(initialDraft) { mutableStateOf(initialDraft.prefix) }
    var firstName by remember(initialDraft) { mutableStateOf(initialDraft.firstName) }
    var middleName by remember(initialDraft) { mutableStateOf(initialDraft.middleName) }
    var surname by remember(initialDraft) { mutableStateOf(initialDraft.surname) }
    var suffix by remember(initialDraft) { mutableStateOf(initialDraft.suffix) }
    var nickname by remember(initialDraft) { mutableStateOf(initialDraft.nickname) }
    var showMoreNameFields by remember(initialDraft) {
        mutableStateOf(
            initialDraft.prefix.isNotBlank() ||
                initialDraft.middleName.isNotBlank() ||
                initialDraft.suffix.isNotBlank() ||
                initialDraft.nickname.isNotBlank()
        )
    }

    var phones by remember(initialDraft) {
        mutableStateOf(initialDraft.phones.ifEmpty { listOf(EditableContactPhone("")) })
    }
    var emails by remember(initialDraft) { mutableStateOf(initialDraft.emails) }
    var company by remember(initialDraft) { mutableStateOf(initialDraft.company) }
    var jobTitle by remember(initialDraft) { mutableStateOf(initialDraft.jobTitle) }
    var address by remember(initialDraft) { mutableStateOf(initialDraft.address) }
    var notes by remember(initialDraft) { mutableStateOf(initialDraft.notes) }

    var previewPhotoUri by remember(initialDraft) { mutableStateOf(initialDraft.photoUri) }
    var photoBytes by remember(initialDraft) { mutableStateOf(initialDraft.photoBytes) }
    var removePhoto by remember(initialDraft) { mutableStateOf(false) }
    var showPhotoSourceDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    var isSaving by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val compressed = withContext(Dispatchers.IO) { decodeBoundedJpeg(context, uri) }
                if (compressed != null) {
                    photoBytes = compressed
                    previewPhotoUri = uri.toString()
                    removePhoto = false
                } else {
                    Toast.makeText(context, "Could not read selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingCameraUri
        if (captured && uri != null) {
            scope.launch {
                val compressed = withContext(Dispatchers.IO) { decodeBoundedJpeg(context, uri) }
                if (compressed != null) {
                    photoBytes = compressed
                    previewPhotoUri = uri.toString()
                    removePhoto = false
                } else {
                    Toast.makeText(context, "Could not process captured photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val canSave = !isSaving && (
        firstName.isNotBlank() ||
            surname.isNotBlank() ||
            nickname.isNotBlank() ||
            company.isNotBlank() ||
            phones.any { it.number.isNotBlank() }
        )

    fun performSave() {
        if (!canSave) return
        val hasWritePerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasWritePerm) {
            Toast.makeText(context, "Contacts write permission required", Toast.LENGTH_SHORT).show()
            return
        }
        isSaving = true
        val draft = initialDraft.copy(
            accountName = selectedAccount.name,
            accountType = selectedAccount.type,
            prefix = prefix.trim(),
            firstName = firstName.trim(),
            middleName = middleName.trim(),
            surname = surname.trim(),
            suffix = suffix.trim(),
            nickname = nickname.trim(),
            phones = phones,
            emails = emails,
            company = company.trim(),
            jobTitle = jobTitle.trim(),
            address = address.trim(),
            notes = notes.trim(),
            photoUri = previewPhotoUri,
            photoBytes = photoBytes,
            removePhoto = removePhoto
        )
        scope.launch {
            val savedId: Long? = if (isEditing) {
                if (contactsRepository.updateContact(draft)) initialDraft.contactId else null
            } else {
                contactsRepository.createContact(draft)
            }
            isSaving = false
            if (savedId != null) {
                Toast.makeText(context, if (isEditing) "Contact updated" else "Contact created", Toast.LENGTH_SHORT).show()
                onSaved(savedId)
            } else {
                Toast.makeText(
                    context,
                    if (isEditing) "Failed to update contact" else "Failed to create contact",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val predictiveBackMod = com.aura.phone.ui.navigation.rememberPredictiveBackModifier(enabled = true) {
        if (!isSaving) onDismiss()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .modalTouchBoundary()
            .then(predictiveBackMod)
            .background(palette.background)
            .statusBarsPadding()
            .safeNavigationAndImePadding()
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { if (!isSaving) onDismiss() },
                modifier = Modifier.size(48.dp)
            ) {
                LineIcon(R.drawable.ic_line_close, contentDescription = "Close editor", tint = palette.primaryText)
            }
            Text(
                text = if (isEditing) "Edit contact" else "New contact",
                fontFamily = EditorialSerifFamily,
                fontSize = 22.sp,
                color = palette.primaryText,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (canSave) palette.primaryText else palette.secondarySurface)
                    .clickable(enabled = canSave, role = Role.Button) { performSave() }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (isSaving) "Saving..." else "Save",
                    fontFamily = NeutralSansFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (canSave) palette.background else palette.tertiaryText
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Avatar Picker + Save Location Account Selector
            item(key = "avatar_and_account") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(palette.secondarySurface)
                            .border(1.dp, palette.subtleOutline, CircleShape)
                            .clickable(role = Role.Button) { showPhotoSourceDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!removePhoto && !previewPhotoUri.isNullOrBlank()) {
                            AsyncImage(
                                model = previewPhotoUri,
                                contentDescription = "Contact photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            ContactAvatar(
                                displayName = firstName.ifBlank { surname }.ifBlank { "?" },
                                photoUri = null,
                                size = 92.dp,
                                useDotMatrix = false
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (!removePhoto && !previewPhotoUri.isNullOrBlank()) "Change photo" else "Add photo",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showPhotoSourceDialog = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )

                    if (!isEditing && availableAccounts.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        SegmentedListItem(
                            index = 0,
                            count = 1,
                            onClick = { showAccountPicker = true }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Save to", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
                                Text(
                                    text = selectedAccount.label,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else if (isEditing) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Account: ${selectedAccount.label}",
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.sp,
                            color = palette.tertiaryText
                        )
                    }
                }
            }

            // Name Fields
            item(key = "name_fields") {
                SegmentedSectionLabel("Name")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorTextField(
                        value = firstName,
                        onValueChange = { firstName = it },
                        label = "First name"
                    )
                    EditorTextField(
                        value = surname,
                        onValueChange = { surname = it },
                        label = "Surname"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showMoreNameFields = !showMoreNameFields }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(
                            iconRes = if (showMoreNameFields) R.drawable.ic_line_chevron_up else R.drawable.ic_line_chevron_down,
                            contentDescription = null,
                            tint = palette.secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (showMoreNameFields) "Hide extra name fields" else "Prefix, middle, suffix, nickname",
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            color = palette.secondaryText
                        )
                    }
                    AnimatedVisibility(visible = showMoreNameFields) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditorTextField(value = prefix, onValueChange = { prefix = it }, label = "Prefix")
                            EditorTextField(value = middleName, onValueChange = { middleName = it }, label = "Middle name")
                            EditorTextField(value = suffix, onValueChange = { suffix = it }, label = "Suffix")
                            EditorTextField(value = nickname, onValueChange = { nickname = it }, label = "Nickname")
                        }
                    }
                }
            }

            // Phone Numbers
            item(key = "phone_fields") {
                SegmentedSectionLabel("Phone numbers")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    phones.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.primarySurface)
                                    .border(0.75.dp, palette.subtleOutline, RoundedCornerShape(12.dp))
                                    .clickable {
                                        val nextType = cyclePhoneType(entry.type)
                                        phones = phones.toMutableList().also {
                                            it[idx] = entry.copy(type = nextType)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 15.dp)
                            ) {
                                Text(
                                    text = phoneTypeLabel(entry.type),
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.sp,
                                    color = palette.primaryText
                                )
                            }
                            EditorTextField(
                                value = entry.number,
                                onValueChange = { newVal ->
                                    phones = phones.toMutableList().also {
                                        it[idx] = entry.copy(number = newVal)
                                    }
                                },
                                label = "Phone",
                                modifier = Modifier.weight(1f)
                            )
                            if (phones.size > 1) {
                                IconButton(onClick = {
                                    phones = phones.toMutableList().also { it.removeAt(idx) }
                                }) {
                                    LineIcon(R.drawable.ic_line_delete, contentDescription = "Remove phone", tint = palette.secondaryText)
                                }
                            }
                        }
                    }
                    AddRowChip("Add phone number") {
                        phones = phones + EditableContactPhone("")
                    }
                }
            }

            // Emails
            item(key = "email_fields") {
                SegmentedSectionLabel("Email")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    emails.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.primarySurface)
                                    .border(0.75.dp, palette.subtleOutline, RoundedCornerShape(12.dp))
                                    .clickable {
                                        val nextType = cycleEmailType(entry.type)
                                        emails = emails.toMutableList().also {
                                            it[idx] = entry.copy(type = nextType)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 15.dp)
                            ) {
                                Text(
                                    text = emailTypeLabel(entry.type),
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 13.sp,
                                    color = palette.primaryText
                                )
                            }
                            EditorTextField(
                                value = entry.address,
                                onValueChange = { newVal ->
                                    emails = emails.toMutableList().also {
                                        it[idx] = entry.copy(address = newVal)
                                    }
                                },
                                label = "Email",
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                emails = emails.toMutableList().also { it.removeAt(idx) }
                            }) {
                                LineIcon(R.drawable.ic_line_delete, contentDescription = "Remove email", tint = palette.secondaryText)
                            }
                        }
                    }
                    AddRowChip("Add email") {
                        emails = emails + EditableContactEmail("")
                    }
                }
            }

            // Organization, Address & Notes
            item(key = "extra_fields") {
                SegmentedSectionLabel("Details")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorTextField(value = company, onValueChange = { company = it }, label = "Company")
                    EditorTextField(value = jobTitle, onValueChange = { jobTitle = it }, label = "Job title")
                    EditorTextField(value = address, onValueChange = { address = it }, label = "Address", singleLine = false)
                    EditorTextField(value = notes, onValueChange = { notes = it }, label = "Notes", singleLine = false)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAccountPicker) {
        AlertDialog(
            onDismissRequest = { showAccountPicker = false },
            containerColor = palette.bottomSheet,
            title = { Text("Save contact to", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    availableAccounts.forEachIndexed { idx, opt ->
                        SegmentedListItem(
                            index = idx,
                            count = availableAccounts.size,
                            onClick = {
                                selectedAccount = opt
                                showAccountPicker = false
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(opt.label, fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                                if (opt == selectedAccount) {
                                    Text("Active", fontFamily = NeutralSansFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccountPicker = false }) {
                    Text("Close", color = palette.secondaryText)
                }
            }
        )
    }

    if (showPhotoSourceDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoSourceDialog = false },
            containerColor = palette.bottomSheet,
            title = { Text("Contact photo", fontFamily = EditorialSerifFamily, color = palette.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val hasExisting = !removePhoto && !previewPhotoUri.isNullOrBlank()
                    val count = if (hasExisting) 3 else 2
                    SegmentedListItem(
                        index = 0,
                        count = count,
                        onClick = {
                            showPhotoSourceDialog = false
                            galleryLauncher.launch("image/*")
                        }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineIcon(R.drawable.ic_line_photo, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Choose from gallery", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                        }
                    }
                    SegmentedListItem(
                        index = 1,
                        count = count,
                        onClick = {
                            showPhotoSourceDialog = false
                            val photoDir = File(context.cacheDir, "contact_photos").apply { mkdirs() }
                            val file = File(photoDir, "capture_${System.currentTimeMillis()}.jpg")
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            pendingCameraUri = uri
                            cameraLauncher.launch(uri)
                        }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            LineIcon(R.drawable.ic_line_camera, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Take photo", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.primaryText)
                        }
                    }
                    if (hasExisting) {
                        SegmentedListItem(
                            index = 2,
                            count = count,
                            onClick = {
                                showPhotoSourceDialog = false
                                previewPhotoUri = null
                                photoBytes = null
                                removePhoto = true
                            }
                        ) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                LineIcon(R.drawable.ic_line_delete, contentDescription = null, tint = palette.missedCallRed, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(12.dp))
                                Text("Remove photo", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.missedCallRed)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPhotoSourceDialog = false }) {
                    Text("Cancel", color = palette.secondaryText)
                }
            }
        )
    }
}

@Composable
private fun EditorTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true
) {
    val palette = LocalAuraPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = palette.secondaryText) },
        singleLine = singleLine,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.primaryText,
            unfocusedTextColor = palette.primaryText,
            focusedBorderColor = palette.primaryText,
            unfocusedBorderColor = palette.subtleOutline,
            focusedContainerColor = palette.primarySurface,
            unfocusedContainerColor = palette.primarySurface
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun AddRowChip(label: String, onClick: () -> Unit) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.primarySurface)
            .border(0.75.dp, palette.subtleOutline, CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(R.drawable.ic_line_add, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
    }
}

private fun phoneTypeLabel(type: Int): String = when (type) {
    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"
    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Home"
    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Work"
    ContactsContract.CommonDataKinds.Phone.TYPE_MAIN -> "Main"
    else -> "Other"
}

private fun cyclePhoneType(current: Int): Int = when (current) {
    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> ContactsContract.CommonDataKinds.Phone.TYPE_HOME
    ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> ContactsContract.CommonDataKinds.Phone.TYPE_WORK
    ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> ContactsContract.CommonDataKinds.Phone.TYPE_MAIN
    ContactsContract.CommonDataKinds.Phone.TYPE_MAIN -> ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
    else -> ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
}

private fun emailTypeLabel(type: Int): String = when (type) {
    ContactsContract.CommonDataKinds.Email.TYPE_HOME -> "Home"
    ContactsContract.CommonDataKinds.Email.TYPE_WORK -> "Work"
    else -> "Other"
}

private fun cycleEmailType(current: Int): Int = when (current) {
    ContactsContract.CommonDataKinds.Email.TYPE_HOME -> ContactsContract.CommonDataKinds.Email.TYPE_WORK
    ContactsContract.CommonDataKinds.Email.TYPE_WORK -> ContactsContract.CommonDataKinds.Email.TYPE_OTHER
    else -> ContactsContract.CommonDataKinds.Email.TYPE_HOME
}

private fun decodeBoundedJpeg(context: Context, uri: Uri, maxDimPx: Int = 512): ByteArray? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > maxDimPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return@runCatching null

        val scaled = if (decoded.width > maxDimPx || decoded.height > maxDimPx) {
            val ratio = maxDimPx.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true
            ).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
        scaled.recycle()
        out.toByteArray()
    }.getOrNull()
}
