package app.routesight.mobile

/**
 * Lightweight, fully offline translation. English text is the key; [Hindi.words] holds the Hindi.
 * A unit test scans the sources so every string passed to t(...) must have a translation.
 */
fun t(en: String): String = if (AppSettings.language == "hi") Hindi.words[en] ?: en else en

/** Template form: placeholders like %s / %d are filled after translation. */
fun t(en: String, vararg args: Any?): String = String.format(t(en), *args)

/** Translates messages produced by the ledger and warehouse rules, including ones that carry a code. */
fun tm(message: String): String {
    if (AppSettings.language != "hi") return message
    Regex("Location does not match\\. Check the label at (\\w+)\\.").matchEntire(message)?.let { return t("Location does not match. Check the label at %s.", it.groupValues[1]) }
    Regex("Label reads “(.*)”\\. This transfer expects (.+)\\.").matchEntire(message)?.let { return t("Label reads “%s”. This transfer expects %s.", it.groupValues[1], it.groupValues[2]) }
    return t(message)
}

/** Handoff line such as "Picked up at M05" in the current language. */
fun handoff(stage: Int, code: String): String = t(Warehouse.verbs[stage] + " at %s", code)
