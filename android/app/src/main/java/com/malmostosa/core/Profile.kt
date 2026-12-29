package com.malmostosa.core

enum class Sex { M, F }

/**
 * Who uses the app ([me]) and who they write to ([them]): picks the words, the palette and the mascot.
 * The labels inside the code stay "preciosa / misteriosa / malmostosa"; [label] and [myLabel] say them right.
 * Male side: precioso / misterioso / malamente.
 */
data class Profile(val me: Sex = Sex.M, val them: Sex = Sex.F) {
    private val f = them == Sex.F
    private val iF = me == Sex.F

    /** A word about them / about me. */
    fun t(fem: String, masc: String) = if (f) fem else masc
    fun i(fem: String, masc: String) = if (iF) fem else masc

    val genderKey get() = if (f) "f" else "m"   // what Gender.guess returns for the chats that count
    val lei get() = t("lei", "lui")
    val leiCap get() = t("Lei", "Lui")
    val la get() = t("la", "lo")                // "la insegui"
    val le get() = t("le", "gli")               // "le mandi"
    val girl get() = t("ragazza", "ragazzo")
    val girls get() = t("ragazze", "ragazzi")
    val girlsCap get() = t("Ragazze", "Ragazzi")
    val love get() = t("Falla innamorarla", "Fallo innamorarlo")
    val liars get() = t("Mentirose", "Mentirosi")
    val liar get() = t("mentirosa", "mentiroso")
    val myLiar get() = i("mentirosa", "mentiroso")
    val myLiarTitle get() = i("E tu sei una mentirosa?", "E tu sei un mentiroso?")

    fun label(key: String) = if (f) key else MALE[key] ?: key
    fun labels(key: String) = if (f) PLURAL_F[key] ?: key else PLURAL_M[key] ?: key
    fun myLabel(key: String) = if (iF) key else MALE[key] ?: key
    /** Title of the section that judges the owner. */
    val myTitle get() = i("Sei una Malmostosa?", "Sei un Malamente?")

    companion object {
        val DEFAULT = Profile()
        val MALE = mapOf("preciosa" to "precioso", "misteriosa" to "misterioso", "malmostosa" to "malamente")
        private val PLURAL_F = mapOf("preciosa" to "preciose", "misteriosa" to "misteriose", "malmostosa" to "malmostose")
        private val PLURAL_M = mapOf("preciosa" to "preciosi", "misteriosa" to "misteriosi", "malmostosa" to "malamente")
    }
}
