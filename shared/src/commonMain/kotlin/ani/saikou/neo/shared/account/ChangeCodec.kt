package ani.saikou.neo.shared.account

// How a show's waiting changes are written in the queue files: `kind;value` pairs, after `at;<seconds>` when it's known.
// Nothing here may contain the separator, so the values with free text are written in hex.

private const val AT = "at"
private const val FIELD = ","

internal fun encodeChanges(
    changes: List<MalChange>,
    madeAt: Long,
): List<String> = (if (madeAt > 0) listOf(AT, "$madeAt") else emptyList()) + changes.flatMap { it.fields().toList() }

/** The time the changes were first made, 0 if not kept, and the changes, or null if any of them can't be read. */
internal fun decodeChanges(parts: List<String>): Pair<Long, List<MalChange>>? {
    if (parts.isEmpty() || parts.size % 2 != 0) return null
    var madeAt = 0L
    val changes = mutableListOf<MalChange>()
    for ((kind, value) in parts.chunked(2)) {
        if (kind == AT) {
            madeAt = value.toLongOrNull() ?: return null
        } else {
            changes += change(kind, value) ?: return null
        }
    }
    return changes.takeIf { it.isNotEmpty() }?.let { madeAt to it }
}

private fun MalChange.fields(): Pair<String, String> =
    when (this) {
        is MalChange.Watched -> "watched" to "$episode"
        is MalChange.Status -> "status" to to.name
        MalChange.Removed -> "removed" to ""
        is MalChange.MarkedWatched -> "marked" to "$upTo"
        is MalChange.MarkedUnwatched -> "unmarked" to "$episode"
        is MalChange.MovedBack -> "moved" to "$progress"
        is MalChange.Scored -> "scored" to "$raw"
        is MalChange.Started -> "started" to dateText(date?.onEntry)
        is MalChange.Finished -> "finished" to dateText(date?.onEntry)
        is MalChange.Rewatched -> "rewatched" to "$times"
        is MalChange.Private -> "private" to (if (on) "1" else "0")
        is MalChange.Restored -> "restored" to (entryText(before) + FIELD + appliedText(after))
    }

// A change this version doesn't know, such as one a newer version left, is skipped.
private fun change(
    kind: String?,
    value: String?,
): MalChange? {
    val number = value?.toIntOrNull()
    return when (kind) {
        "watched" -> number?.let(MalChange::Watched)
        "status" -> ListStatus.entries.firstOrNull { it.name == value }?.let(MalChange::Status)
        "removed" -> MalChange.Removed
        "marked" -> number?.let(MalChange::MarkedWatched)
        "unmarked" -> number?.let(MalChange::MarkedUnwatched)
        "moved" -> number?.let(MalChange::MovedBack)
        "scored" -> number?.let(MalChange::Scored)
        "started" -> setDate(value, MalChange::Started)
        "finished" -> setDate(value, MalChange::Finished)
        "rewatched" -> number?.let(MalChange::Rewatched)
        "private" -> number?.let { MalChange.Private(it == 1) }
        "restored" -> restored(value)
        else -> null
    }
}

// "-" is a date taken off.
private fun setDate(
    value: String?,
    change: (ListDate?) -> MalChange,
): MalChange? {
    if (value == "-") return change(null)
    val date = value?.let(::dateFrom)
    return change(ListDate(date?.year ?: return null, date.month ?: return null, date.day ?: return null))
}

// entry|applied, each a list of fields. An absent entry or snapshot is "-".
private fun restored(value: String?): MalChange? {
    val parts = value?.split(FIELD) ?: return null
    if (parts.size != 2) return null
    val before = if (parts[0] == "-") null else entryFrom(parts[0]) ?: return null
    val after = if (parts[1] == "-") null else appliedFrom(parts[1]) ?: return null
    return MalChange.Restored(before, after)
}

// Entry fields are joined with a bar, as the notes can hold anything.
private const val BAR = "|"

private fun entryText(entry: ListEntry?): String =
    entry?.let {
        listOf(
            it.status.name,
            it.progress,
            if (it.hasStartDate) 1 else 0,
            it.repeat,
            if (it.hasFinishDate) 1 else 0,
            it.id ?: "",
            dateText(it.startedAt),
            dateText(it.completedAt),
            it.score,
            it.notes?.let(::hex) ?: "-",
            if (it.private) 1 else 0,
            if (it.hidden) 1 else 0,
        ).joinToString(BAR)
    } ?: "-"

private fun entryFrom(text: String): ListEntry? {
    val f = text.split(BAR)
    if (f.size != ENTRY_FIELDS) return null
    return ListEntry(
        status = ListStatus.entries.firstOrNull { it.name == f[0] } ?: return null,
        progress = f[1].toIntOrNull() ?: return null,
        hasStartDate = f[2] == "1",
        repeat = f[3].toIntOrNull() ?: return null,
        hasFinishDate = f[4] == "1",
        id = f[5].toIntOrNull(),
        startedAt = dateFrom(f[6]),
        completedAt = dateFrom(f[7]),
        score = f[8].toIntOrNull() ?: return null,
        notes = if (f[9] == "-") null else unhex(f[9]) ?: return null,
        private = f[10] == "1",
        hidden = f[11] == "1",
    )
}

private const val ENTRY_FIELDS = 12

private fun appliedText(applied: AppliedEntry?): String =
    applied?.let { listOf(it.status.name, it.progress, it.repeat, it.score ?: "", flag(it.private)).joinToString(BAR) } ?: "-"

private fun flag(on: Boolean?): String =
    if (on == null) {
        ""
    } else if (on) {
        "1"
    } else {
        "0"
    }

private fun appliedFrom(text: String): AppliedEntry? {
    val f = text.split(BAR)
    // Earlier versions didn't keep private.
    if (f.size !in OLD_APPLIED_FIELDS..APPLIED_FIELDS) return null
    return AppliedEntry(
        ListStatus.entries.firstOrNull { it.name == f[0] } ?: return null,
        f[1].toIntOrNull() ?: return null,
        f[2].toIntOrNull() ?: return null,
        f[3].toIntOrNull(),
        f.getOrNull(OLD_APPLIED_FIELDS)?.takeIf { it.isNotEmpty() }?.let { it == "1" },
    )
}

private const val OLD_APPLIED_FIELDS = 4
private const val APPLIED_FIELDS = 5

// Year-month-day, each part empty when missing, or "-" for no date.
private fun dateText(date: EntryDate?): String = date?.let { "${it.year ?: ""}.${it.month ?: ""}.${it.day ?: ""}" } ?: "-"

private fun dateFrom(text: String): EntryDate? {
    if (text == "-") return null
    val p = text.split(".")
    return EntryDate(p.getOrNull(0)?.toIntOrNull(), p.getOrNull(1)?.toIntOrNull(), p.getOrNull(2)?.toIntOrNull())
}

private fun hex(text: String): String = text.encodeToByteArray().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

private fun unhex(text: String): String? {
    if (text.length % 2 != 0) return null
    val bytes = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toIntOrNull(16)?.toByte() ?: return null }
    return bytes.decodeToString()
}
