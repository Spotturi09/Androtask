package com.androtask.app.model

/**
 * Lightweight input checks. They are deliberately forgiving: they only flag values that are
 * clearly wrong, because a resume field that refuses unusual-but-valid input is worse than
 * one that lets a typo through.
 */
object Validation {
    private val email = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")
    private val phoneChars = Regex("^[+0-9 ()./-]+$")
    private val urlish = Regex("^(https?://)?[^\\s/]+\\.[^\\s/]{2,}(/\\S*)?$", RegexOption.IGNORE_CASE)

    fun isValidEmail(value: String): Boolean = email.matches(value.trim())

    /** 7–15 digits, optionally with +, spaces, brackets, dots or dashes. */
    fun isValidPhone(value: String): Boolean {
        val v = value.trim()
        return phoneChars.matches(v) && v.count { it.isDigit() } in 7..15
    }

    /** A domain with a dot and no spaces, e.g. "linkedin.com/in/you" or "https://you.dev". */
    fun isValidUrl(value: String): Boolean = urlish.matches(value.trim())

    /** Error text for a field, or null when it's empty or looks fine. */
    fun emailError(value: String): String? =
        if (value.isBlank() || isValidEmail(value)) null else "Enter an email like name@example.com"

    fun phoneError(value: String): String? =
        if (value.isBlank() || isValidPhone(value)) null else "Enter a phone number with 7–15 digits"

    fun urlError(value: String): String? =
        if (value.isBlank() || isValidUrl(value)) null else "Enter a web address like example.com/you"

    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /**
     * Reads "2024", "Mar 2024", "March 2024", "03/2024" or "2024-03" into a comparable
     * year * 12 + month value. Returns null for anything else (e.g. "Present", "Summer").
     */
    fun parseMonthYear(value: String): Int? {
        val v = value.trim().lowercase()
        if (v.isEmpty()) return null
        Regex("^(\\d{4})$").find(v)?.let { return it.groupValues[1].toInt() * 12 }
        Regex("^(\\d{4})[-/.](\\d{1,2})$").find(v)?.let {
            val m = it.groupValues[2].toInt(); if (m in 1..12) return it.groupValues[1].toInt() * 12 + m - 1
        }
        Regex("^(\\d{1,2})[-/.](\\d{4})$").find(v)?.let {
            val m = it.groupValues[1].toInt(); if (m in 1..12) return it.groupValues[2].toInt() * 12 + m - 1
        }
        Regex("^([a-z]{3,9})\\.?\\s+(\\d{4})$").find(v)?.let {
            val m = months.indexOf(it.groupValues[1].take(3))
            if (m >= 0) return it.groupValues[2].toInt() * 12 + m
        }
        return null
    }

    /** Short month names as shown on resumes, January first. */
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "Mar 2024" for year 2024 and [month] 0..11 — the format [parseMonthYear] reads back. */
    fun formatMonthYear(year: Int, month: Int): String = "${monthNames[month]} $year"

    /** Error for an end date that is before the start date; null when fine or not comparable. */
    fun dateRangeError(start: String, end: String): String? {
        val s = parseMonthYear(start) ?: return null
        val e = parseMonthYear(end) ?: return null
        // A year-only value covers the whole year, so "2020" to "Mar 2020" is fine.
        val endYearOnly = Regex("^\\d{4}$").matches(end.trim())
        val effectiveEnd = if (endYearOnly) e + 11 else e
        return if (effectiveEnd < s) "End date is before the start date" else null
    }

    private val placeholder = Regex("\\[[^\\[\\]\\n]{1,40}]")

    /** Template placeholders such as "[X]" or "[languages]" left in [text]. */
    fun placeholders(text: String): List<String> = placeholder.findAll(text).map { it.value }.toList()
}

/** Every placeholder still in the resume, e.g. "[X]", without duplicates. */
fun Resume.placeholders(): List<String> = buildList {
    fun scan(t: String) = addAll(Validation.placeholders(t))
    with(personal) { listOf(fullName, jobTitle, email, phone, location, website, linkedin).forEach(::scan) }
    scan(summary)
    experience.forEach { listOf(it.role, it.company, it.location, it.description).forEach(::scan) }
    education.forEach { listOf(it.degree, it.school, it.location, it.details).forEach(::scan) }
    projects.forEach { listOf(it.name, it.link, it.description).forEach(::scan) }
    certifications.forEach { listOf(it.name, it.issuer).forEach(::scan) }
    references.forEach { listOf(it.name, it.position, it.contact).forEach(::scan) }
    skills.forEach { scan(it.name) }
    languages.forEach { scan(it.name) }
    scan(customTitle); scan(customContent)
}.distinct()

/** Field problems that should be fixed before sharing, as short human-readable notes. */
fun Resume.problems(): List<String> = buildList {
    Validation.emailError(personal.email)?.let { add("Check your email address") }
    Validation.phoneError(personal.phone)?.let { add("Check your phone number") }
    if (Validation.urlError(personal.linkedin) != null) add("Check your LinkedIn address")
    if (Validation.urlError(personal.website) != null) add("Check your website address")
    experience.forEach { e ->
        if (!e.current && Validation.dateRangeError(e.startDate, e.endDate) != null)
            add("Fix the dates for ${e.role.ifBlank { e.company }.ifBlank { "a job" }}")
    }
    education.forEach { e ->
        if (Validation.dateRangeError(e.startDate, e.endDate) != null)
            add("Fix the dates for ${e.degree.ifBlank { e.school }.ifBlank { "an education entry" }}")
    }
    val ph = placeholders()
    if (ph.isNotEmpty()) add("Replace the placeholder text ${ph.take(3).joinToString(", ")}")
}
