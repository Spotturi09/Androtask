package com.androtask.app.model

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

/**
 * Formats phone numbers for a resume in international form ("+91 98765 43210"), so they work
 * for recruiters abroad. Numbers without a country code are read as local to [region], the
 * user's country. Anything that isn't a valid number is returned unchanged: a resume field
 * must never rewrite what the user typed into something else.
 */
object PhoneFormat {
    private val util by lazy { PhoneNumberUtil.getInstance() }

    /** [region] is an ISO 3166 country code such as "IN" or "GB"; blank means unknown. */
    fun format(raw: String, region: String): String {
        val v = raw.trim()
        if (v.isEmpty()) return raw
        return try {
            val number = util.parse(v, region.uppercase().ifBlank { "ZZ" })
            if (util.isValidNumber(number)) util.format(number, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL) else raw
        } catch (e: NumberParseException) {
            raw
        }
    }
}
