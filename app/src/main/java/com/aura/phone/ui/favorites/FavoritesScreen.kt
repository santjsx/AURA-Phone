package com.aura.phone.ui.favorites

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.designsystem.components.ContactAvatar
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.model.ContactItem

@Composable
fun FavoritesScreen(
    contactsRepository: ContactsRepository,
    onCallClick: (number: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val favorites by remember(contactsRepository) { contactsRepository.getStarredContacts() }.collectAsState(initial = emptyList())

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (favorites.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_star,
                        contentDescription = null,
                        tint = palette.tertiaryText,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "No Favourites",
                        fontFamily = NeutralSansFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Star contacts in Contacts to access them here.",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "fav_hdr") {
                    SegmentedSectionLabel("Favourites")
                }
                itemsIndexed(favorites, key = { idx, c -> "${c.id}_${c.lookupKey}_$idx" }) { idx, contact ->
                    SegmentedListItem(
                        index = idx,
                        count = favorites.size,
                        onClick = { contact.primaryPhone?.let { onCallClick(it.number) } }
                    ) {
                        FavoriteListRow(
                            contact = contact,
                            onCall = { contact.primaryPhone?.let { onCallClick(it.number) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FavoriteListRow(
    contact: ContactItem,
    onCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
            .semantics {
                contentDescription = "Call favorite ${contact.displayName}"
                role = Role.Button
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            size = 40.dp
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.displayName,
                fontFamily = NeutralSansFamily,
                fontSize = 16.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            contact.primaryPhone?.let { phone ->
                Text(
                    text = "${phone.label} · ${phone.number}",
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.sp,
                    color = palette.secondaryText,
                    maxLines = 1
                )
            }
        }
        IconButton(onClick = onCall, modifier = Modifier.size(44.dp)) {
            LineIcon(R.drawable.ic_line_call, contentDescription = "Call", tint = palette.primaryText, modifier = Modifier.size(20.dp))
        }
    }
}
