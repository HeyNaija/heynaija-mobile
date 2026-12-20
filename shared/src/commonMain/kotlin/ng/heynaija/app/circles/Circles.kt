package ng.heynaija.app.circles

import ng.heynaija.app.api.CIRCLE_SET
import ng.heynaija.app.api.Circle
import ng.heynaija.app.api.CircleRefusal

// Circles (ADR 0053 in the web repository): a private place for each set and each whole
// school, where only the people in it read and write. The words here follow the web's
// apps/web/lib/circles.ts, so both say the same; they are kept apart from the screens so
// they can be tested.

/** "Just you so far", "2 people": everyone in it, the member included. For someone who left it the count no longer holds them. */
fun circleMembersText(members: Int, joined: Boolean = true): String {
    if (!joined) {
        if (members <= 0) return "No one now"
        return if (members == 1) "1 person" else "${grouped(members)} people"
    }
    if (members <= 1) return "Just you so far"
    return "${grouped(members)} people"
}

/** Who can see what is posted in a circle, said plainly, as ADR 0053 asks. */
fun circlePrivacyText(circle: Circle): String {
    val who = if (circle.kind == CIRCLE_SET) {
        "people who added ${circle.school.name} and finished there in ${circle.year}"
    } else {
        "people who added ${circle.school.name} and chose Anyone from this school"
    }
    return "Only $who can see what is posted here. HeyNaija doesn’t check who went where, so anyone can add a school."
}

/** What a circle with nobody else in it says: who will join it. */
fun circleAloneText(circle: Circle): String =
    if (circle.kind == CIRCLE_SET) {
        "No one else is in this circle yet. Anyone who adds ${circle.school.name} with ${circle.year} as their last year, and lets their years find them, joins it."
    } else {
        "No one else is in this circle yet. Anyone who adds ${circle.school.name} and chooses Anyone from this school joins it."
    }

/** What a post, a reply or an update in a circle is: the composer's line under it says where it stays. */
enum class CircleWriting { Post, Reply, Update }

/** The composer's line for writing in the circle called [name]. */
fun circleComposerText(name: String, what: CircleWriting): String {
    val which = when (what) {
        CircleWriting.Reply -> "Replies here stay"
        CircleWriting.Update -> "Updates stay"
        CircleWriting.Post -> "This post stays"
    }
    return "$which in $name. Only the people in it can see ${if (what == CircleWriting.Post) "it" else "them"}."
}

/** A screen's heading and words when the API refused a circle. */
data class RefusalWords(val title: String, val detail: String)

fun circleRefusalWords(refusal: CircleRefusal): RefusalWords = when (refusal) {
    CircleRefusal.LeftCircle -> RefusalWords("You left this circle", "Join it again to see its posts and people.")
    CircleRefusal.AdultsOnly -> RefusalWords("Circles are for adults", "Circles are for members aged 18 and over.")
    CircleRefusal.NotInCircle -> RefusalWords(
        "You’re not in this circle",
        "A circle is only for the people who added its school with the same years. If you were there, add the school with your years and choose who can find you.",
    )
}

/** The posting refusals about circles, in the member's words; null for any other code. */
fun circlePostRefusal(code: String?): String? = when (code) {
    "not_in_circle" -> "You are not in this circle, so you can’t post in it."
    "left_circle" -> "You left this circle. Join it again to post in it."
    "adults_only" -> "Circles are for members aged 18 and over."
    "circle_quote" -> "A post in a circle can’t be quoted, and can’t quote another post."
    "circle_community" -> "A post in a circle can’t also be in a community."
    "circle_mismatch" -> "This conversation isn’t in that circle."
    "circle_repost" -> "A post in a circle can’t be reposted."
    else -> null
}

/** The member's circles in the order Your circles lists them: the ones they are in, newest post first, then the ones they left. */
data class SortedCircles(val joined: List<Circle>, val left: List<Circle>)

fun sortCircles(circles: List<Circle>): SortedCircles {
    val newest = compareByDescending<Circle> { it.lastPostAt.orEmpty() }.thenBy { it.name }
    return SortedCircles(
        joined = circles.filter { it.joined }.sortedWith(newest),
        left = circles.filterNot { it.joined }.sortedBy { it.name },
    )
}

/** A school's circles the member is in, its set's first. */
fun circlesAt(circles: List<Circle>, slug: String): List<Circle> =
    circles.filter { it.school.slug == slug }.sortedBy { if (it.kind == CIRCLE_SET) 0 else 1 }

/** The short name of a circle at a school whose name is already shown: "2009 set" or "All years". */
fun circleShortName(circle: Circle): String = if (circle.kind == CIRCLE_SET) "${circle.year} set" else "All years"

/** Under "People": the circle, then its school ("2009 set · SDA Eleyi"); its full name when the school's is not known. */
fun circlePeopleSubtitle(circle: Circle): String =
    if (circle.school.name.isBlank()) circle.name else "${circleShortName(circle)} · ${circle.school.name}"

/** What a circle's screen says after one of its actions. */
enum class CircleDone(val text: String) {
    Left("You left this circle. Its posts and people are hidden from you until you join again."),
    Joined("You’re back in this circle."),
    FollowingOn("This circle’s posts will show in your Following feed."),
    FollowingOff("This circle’s posts won’t show in your Following feed. They stay here."),
    Busy("You’ve done that a lot in a short time. Wait a minute and try again."),
    Failed("That didn’t work. Try again."),
}

/** What to write in a circle's box: to the set, or to everyone from the school. */
fun circlePlaceholder(circle: Circle): String =
    if (circle.kind == CIRCLE_SET) "Say something to your ${circle.year} set" else "Say something to everyone from ${circle.school.name}"

/** 1,234: a count with its thousands marked, as the web's en-NG numbers. */
private fun grouped(n: Int): String = n.toString().reversed().chunked(3).joinToString(",").reversed()
