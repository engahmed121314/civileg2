package com.civileg.app.domain.entities

/**
 * The design code a stored project record names, and what a save writes back.
 *
 * A record's code is a string some earlier version of the app wrote. A build that does not know that
 * string used to substitute ECP without a word: the project reopened under a code the engineer never
 * chose, and the next save wrote ECP over the stored string, so a record the next version could have
 * read became one nothing ever wrote. The substitution still happens, because a page has to design
 * under something; what changes is that the substitution is named to the engineer and that a save
 * leaves the stored string alone.
 */
object StoredDesignCode {

    /** A stored string and the code this build reads it as. [substituted] when it is not one of ours. */
    data class Resolution(val code: DesignCode, val savedRaw: String, val substituted: Boolean)

    /** The code this build reads [raw] as. An unknown or blank string reads as ECP, and says so. */
    fun resolve(raw: String?): Resolution {
        val text = raw?.trim().orEmpty()
        val known = DesignCode.entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
        return if (known != null) Resolution(known, text, false)
        else Resolution(DesignCode.ECP, text, true)
    }

    /**
     * The string a save writes for a row that already exists.
     *
     * A row whose stored code this build cannot read keeps that string: a save must not turn a record
     * into one this app never wrote. A blank stored string, or one this build reads, takes the code the
     * user chose.
     */
    fun onSave(storedRaw: String?, chosen: DesignCode): String {
        val stored = storedRaw?.trim().orEmpty()
        if (stored.isEmpty()) return chosen.name
        return if (resolve(stored).substituted) stored else chosen.name
    }
}
