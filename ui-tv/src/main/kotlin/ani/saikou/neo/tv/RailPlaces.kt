package ani.saikou.neo.tv

import ani.saikou.neo.tv.ui.Section

/** The section the sidebar marks for the screen at the top of this back stack: the one it was opened from. */
internal fun List<Screen>.railSection(): Section = asReversed().firstNotNullOfOrNull { it.ownSection() } ?: Section.HOME

/** The section this screen is the first page of, or null for one opened from a section. */
internal fun Screen.ownSection(): Section? =
    when (this) {
        Screen.Home -> Section.HOME
        is Screen.Section -> section
        Screen.Sources, Screen.Updates -> Section.SETTINGS
        Screen.SignedOutProfile -> Section.PROFILE
        else -> null
    }

/** Leaves only Home and [place] above it, so Back from any section goes Home. A section already there keeps its state. */
internal fun MutableList<Screen>.goTo(place: Screen) {
    val keep = setOf(Screen.Home, place)
    // From the top, so the list is always a back stack that could be shown.
    for (index in lastIndex downTo 1) if (this[index] !in keep || indexOf(this[index]) != index) removeAt(index)
    if (place !in this) add(place)
}
