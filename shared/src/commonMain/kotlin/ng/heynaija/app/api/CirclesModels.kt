package ng.heynaija.app.api

import kotlinx.serialization.Serializable

// Circles (ADR 0053 in the web repository): a private place for each set and each
// whole school, where only the people in it read and write. The API decides who is
// in one; these follow its answers (the web's apps/web/lib/circles.ts).

/** A set's circle: everyone in one set at the school (ADR 0051: the year they finished, or the set they picked). */
const val CIRCLE_SET = "set"

/** A school's circle for all its years. */
const val CIRCLE_ALL_YEARS = "all_years"

/** One of the member's circles, as `GET /v1/circles` and `/v1/circles/:id` give it. */
@Serializable
data class Circle(
    val id: String,
    /** [CIRCLE_SET] or [CIRCLE_ALL_YEARS]. */
    val kind: String = CIRCLE_SET,
    /** The year the set finished; null for the all-years circle. */
    val year: Int? = null,
    /** "Seventh-day Adventist Secondary School, Eleyi · 2009 set". */
    val name: String = "",
    val school: SchoolRef = SchoolRef(),
    /** How many are in it now, the member included. */
    val members: Int = 0,
    /** False after Leave this circle, until Join again. */
    val joined: Boolean = true,
    /** Show in my Following feed. */
    val inFollowing: Boolean = true,
    /** When its newest post the member could see was written (ISO 8601), if it has one. */
    val lastPostAt: String? = null,
)

@Serializable
internal data class CircleList(val circles: List<Circle> = emptyList())

/** The circle a post was written in, as a post (and a notification's post) carries it. */
@Serializable
data class PostCircle(val id: String, val name: String = "", val school: String = "")

/** Why the API refused a circle: 403 with one of these codes. */
enum class CircleRefusal(val code: String) {
    NotInCircle("not_in_circle"),
    LeftCircle("left_circle"),
    AdultsOnly("adults_only"),
    ;

    companion object {
        fun of(code: String?): CircleRefusal? = entries.firstOrNull { it.code == code }
    }
}

/** A circle's answer: what was asked for, or why it cannot be shown. */
sealed interface CircleAnswer<out T> {
    data class Shown<T>(val value: T) : CircleAnswer<T>
    data class Refused(val refusal: CircleRefusal) : CircleAnswer<Nothing>
}
