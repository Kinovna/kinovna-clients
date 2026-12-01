package cz.kinovna.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import cz.kinovna.api.model.CastDto
import cz.kinovna.api.model.CrewDto
import cz.kinovna.api.model.PersonDto
import cz.kinovna.core.R
import cz.kinovna.core.content.ImageUrls
import cz.kinovna.core.content.People
import cz.kinovna.core.ui.PersonViewModel

/** Creators (row "Directing: … · Writing: …") and a row of cast in the detail; OK on an actor opens their page. */
@Composable
fun TvCredits(cast: List<CastDto>, crew: List<CrewDto>, onOpenPerson: (String) -> Unit) {
    val context = LocalContext.current
    val creators = People.crewByPerson(crew)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // creators (directing, writing…) like actors: focusable cards, OK opens their titles
        if (creators.isNotEmpty()) {
            TvPeopleRow(stringResource(R.string.people_crew), creators, key = { it.personId }) { person ->
                TvPersonCard(person.name, person.jobs.joinToString(" · ") { People.jobLabel(context, it) }, person.image) { onOpenPerson(person.personId) }
            }
        }
        if (cast.isNotEmpty()) {
            TvPeopleRow(stringResource(R.string.people_cast), cast, key = { it.personId.toString() + it.character }) { person ->
                TvPersonCard(person.name, person.character, person.image) { onOpenPerson(person.personId.toString()) }
            }
        }
    }
}

/** Heading and a horizontal row of people. */
@Composable
private fun <T : Any> TvPeopleRow(title: String, people: List<T>, key: (T) -> Any, card: @Composable (T) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        items(people, key = key) { card(it) }
    }
}

/** Round focusable photo with a name and role (enlargement and a gold frame on focus). */
@Composable
private fun TvPersonCard(name: String, role: String?, image: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(Modifier.width(132.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(
            onClick = onClick,
            modifier = modifier.size(112.dp),
            shape = CardDefaults.shape(CircleShape),
            scale = CardDefaults.scale(focusedScale = 1.1f),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.primary), shape = CircleShape)),
            colors = CardDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (image == null) {
                    Text(People.initials(name), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    TvImage(image, ImageUrls.POSTER_TV, Modifier.fillMaxSize())
                }
            }
        }
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!role.isNullOrBlank()) {
            Text(role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Person page on TV: photo, details, biography and a grid of titles from the library (focus on the first title). */
@Composable
fun TvPersonScreen(onOpenItem: (String) -> Unit, viewModel: PersonViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TvLoad(state, onRetry = viewModel::refresh) { person -> TvPersonBody(person, onOpenItem) }
}

@Composable
private fun TvPersonBody(person: PersonDto, onOpenItem: (String) -> Unit) {
    val sections = buildList<Pair<Any, @Composable () -> Unit>> {
        add("person" to { TvPersonHeader(person) })
        add("credits" to { TvPersonCredits(person, onOpenItem) })
    }
    TvSectionColumn(sections, contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 24.dp), spacing = 20.dp)
}

/** Compact header (fits above the title row): photo, field, name, dates, biography. */
@Composable
private fun TvPersonHeader(person: PersonDto) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Box(
            Modifier
                .width(100.dp)
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.border, MaterialTheme.shapes.large),
            contentAlignment = Alignment.Center,
        ) {
            if (person.image == null) {
                Text(People.initials(person.name), style = MaterialTheme.typography.headlineMedium)
            } else {
                TvImage(person.image, ImageUrls.POSTER_TV, Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                Text(person.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                People.knownForLabel(context, person.knownFor)?.let {
                    Text(it.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                person.birthday?.let { born ->
                    val age = if (person.deathday == null) People.age(born, null) else null
                    TvFact(stringResource(R.string.people_born), People.formatDay(born) + (age?.let { " (" + pluralStringResource(R.plurals.people_age, it, it) + ")" } ?: ""))
                }
                person.deathday?.let { died ->
                    val age = People.age(person.birthday, died)
                    TvFact(stringResource(R.string.people_died), People.formatDay(died) + (age?.let { " (" + pluralStringResource(R.plurals.people_age, it, it) + ")" } ?: ""))
                }
                person.placeOfBirth?.let { TvFact(stringResource(R.string.people_birthplace), it) }
            }
            person.biography?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Titles from the library in a row (focus on the first), the person's role below the poster. */
@Composable
private fun TvPersonCredits(person: PersonDto, onOpenItem: (String) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (person.credits.isEmpty()) stringResource(R.string.people_no_titles) else pluralStringResource(R.plurals.people_titles, person.credits.size, person.credits.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            items(person.credits, key = { it.item.id.toString() }) { credit ->
                val first = credit == person.credits.first()
                val focus = if (first) rememberInitialFocus(person.id) else null
                Column(Modifier.width(120.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TvPosterCard(credit.item, { onOpenItem(credit.item.id.toString()) }, if (focus != null) Modifier.focusRequester(focus) else Modifier, width = 120.dp)
                    val roles = People.rolesLabel(context, credit.roles)
                    if (roles.isNotBlank()) {
                        Text(roles, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvFact(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
