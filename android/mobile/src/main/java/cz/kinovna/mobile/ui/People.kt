package cz.kinovna.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import cz.kinovna.api.model.CastDto
import cz.kinovna.api.model.CrewDto
import cz.kinovna.api.model.PersonDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.People
import cz.kinovna.core.ui.PersonViewModel

/** Creators (by job) and a row of cast in the title detail; tapping opens the person page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemCredits(cast: List<CastDto>, crew: List<CrewDto>, onOpenPerson: (String) -> Unit) {
    val context = LocalContext.current
    val groups = People.crewByJob(crew)
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (groups.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                groups.forEach { group ->
                    Column(Modifier.width(150.dp)) {
                        Text(
                            People.jobLabel(context, group.job).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                        group.people.forEach { person ->
                            Text(
                                person.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onOpenPerson(person.personId.toString()) }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
        if (cast.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.people_cast), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(cast, key = { it.personId.toString() + it.character }) { person ->
                        PersonCard(person.name, person.character, person.image) { onOpenPerson(person.personId.toString()) }
                    }
                }
            }
        }
    }
}

/** Round photo of a person, initials without a photo. */
@Composable
fun PersonPhoto(name: String, image: String?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val url = imageUrl(image, ImageUrls.POSTER_PHONE)
        if (url == null) {
            Text(People.initials(name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PersonCard(name: String, role: String?, image: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .width(96.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PersonPhoto(name, image, Modifier.size(84.dp))
        Text(name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!role.isNullOrBlank()) {
            Text(role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Person page: photo, field, dates, biography (expandable) and titles from the library. */
@Composable
fun PersonScreen(onBack: () -> Unit, onOpenItem: (String) -> Unit, viewModel: PersonViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        LoadContent(state, onRetry = viewModel::refresh) { person -> PersonBody(person, onOpenItem) }
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f)),
            modifier = Modifier.padding(8.dp),
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), tint = Color.White) }
    }
}

@Composable
private fun PersonBody(person: PersonDto, onOpenItem: (String) -> Unit) {
    BoxWithConstraints {
        val wide = maxWidth >= 600.dp
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 140.dp else 110.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { PersonHeader(person, wide) }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (person.credits.isEmpty()) stringResource(R.string.people_no_titles) else pluralStringResource(R.plurals.people_titles, person.credits.size, person.credits.size),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(person.credits, key = { it.item.id.toString() }) { credit ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PosterCard(credit.item, onClick = { onOpenItem(credit.item.id.toString()) })
                    val roles = People.rolesLabel(LocalContext.current, credit.roles)
                    if (roles.isNotBlank()) {
                        Text(roles, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonHeader(person: PersonDto, wide: Boolean) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(
            Modifier
                .width(if (wide) 200.dp else 120.dp)
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large),
            contentAlignment = Alignment.Center,
        ) {
            val url = imageUrl(person.image, ImageUrls.POSTER_PHONE)
            if (url != null) {
                AsyncImage(model = url, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(People.initials(person.name), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            People.knownForLabel(context, person.knownFor)?.let {
                Text(it.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            Text(person.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                person.birthday?.let { born ->
                    val age = if (person.deathday == null) People.age(born, null) else null
                    Fact(stringResource(R.string.people_born), People.formatDay(born) + (age?.let { " (" + pluralStringResource(R.plurals.people_age, it, it) + ")" } ?: ""))
                }
                person.deathday?.let { died ->
                    val age = People.age(person.birthday, died)
                    Fact(stringResource(R.string.people_died), People.formatDay(died) + (age?.let { " (" + pluralStringResource(R.plurals.people_age, it, it) + ")" } ?: ""))
                }
                person.placeOfBirth?.let { Fact(stringResource(R.string.people_birthplace), it) }
            }
            if (wide) Biography(person.biography, expanded) { expanded = !expanded }
        }
    }
    if (!wide) {
        Box(Modifier.padding(top = 16.dp)) { Biography(person.biography, expanded) { expanded = !expanded } }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Biography: truncated to 5 lines, More / Less. */
@Composable
private fun Biography(text: String?, expanded: Boolean, onToggle: () -> Unit) {
    if (text.isNullOrBlank()) return
    Column(Modifier.fillMaxWidth()) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            maxLines = if (expanded) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onToggle, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(if (expanded) R.string.people_less else R.string.people_more))
        }
    }
}
