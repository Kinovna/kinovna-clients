package cz.kinovna.core.content

import android.content.Context
import cz.kinovna.api.model.CrewDto
import cz.kinovna.api.model.PersonRoleDto
import cz.kinovna.core.R
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Creators with the same job (e.g. "Writing: A, B"). */
data class CrewGroup(val job: String, val people: List<CrewDto>)

/** One creator with all their jobs in the title (e.g. "Creators · Writing"). */
data class CrewPerson(val personId: String, val name: String, val image: String?, val jobs: List<String>)

/** Texts for people from TMDB (same as on the web: jobs, roles, "known for", dates). */
object People {
    /** Translated creator job (`Director` → "Directing"); an unknown one stays as is. */
    fun jobLabel(context: Context, job: String): String =
        JOBS[job.lowercase().replace(' ', '_')]?.let(context::getString) ?: job

    /** Creators by job in the server's order (most important first). */
    fun crewByJob(crew: List<CrewDto>): List<CrewGroup> =
        crew.groupBy { it.job }.map { (job, people) -> CrewGroup(job, people) }

    /** Creators by person in the server's order (someone with several jobs appears once). */
    fun crewByPerson(crew: List<CrewDto>): List<CrewPerson> =
        crew.groupBy { it.personId }.map { (id, entries) ->
            CrewPerson(id.toString(), entries.first().name, entries.firstNotNullOfOrNull { it.image }, entries.map { it.job }.distinct())
        }

    /** What the person did in the title: characters and jobs ("Paul Atreides · Directing"). */
    fun rolesLabel(context: Context, roles: List<PersonRoleDto>): String = roles.mapNotNull { role ->
        if (role.kind == "cast") role.character ?: context.getString(R.string.people_actor) else role.job?.let { jobLabel(context, it) }
    }.filter { it.isNotBlank() }.joinToString(" · ")

    /** The field the person is known for (`Acting` → "Acting"). */
    fun knownForLabel(context: Context, knownFor: String?): String? =
        knownFor?.let { KNOWN[it.lowercase()]?.let(context::getString) ?: it }

    /** Initials for a person without a photo. */
    fun initials(name: String): String =
        name.split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }

    /** `YYYY-MM-DD` → date in the app language. */
    fun formatDay(day: String): String =
        runCatching { LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) }.getOrDefault(day)

    /** Age as of today (or at the date of death). */
    fun age(birthday: String?, deathday: String?): Int? {
        val born = birthday?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val end = deathday?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        return Period.between(born, end).years.takeIf { it >= 0 }
    }

    private val JOBS = mapOf(
        "director" to R.string.people_job_director,
        "screenplay" to R.string.people_job_screenplay,
        "writer" to R.string.people_job_writer,
        "story" to R.string.people_job_story,
        "novel" to R.string.people_job_novel,
        "creator" to R.string.people_job_creator,
        "original_music_composer" to R.string.people_job_music,
        "director_of_photography" to R.string.people_job_camera,
        "producer" to R.string.people_job_producer,
    )

    private val KNOWN = mapOf(
        "acting" to R.string.people_known_acting,
        "directing" to R.string.people_known_directing,
        "writing" to R.string.people_known_writing,
        "production" to R.string.people_known_production,
        "sound" to R.string.people_known_sound,
        "camera" to R.string.people_known_camera,
        "editing" to R.string.people_known_editing,
        "creator" to R.string.people_known_creator,
    )
}
