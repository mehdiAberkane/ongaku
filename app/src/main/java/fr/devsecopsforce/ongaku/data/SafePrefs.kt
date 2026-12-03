// Lecture défensive des préférences : une valeur enregistrée avec un autre type (ancienne version,
// sauvegarde abîmée) donne la valeur par défaut au lieu de faire planter l'application.
package fr.devsecopsforce.ongaku.data

import android.content.SharedPreferences

fun SharedPreferences.intOr(key: String, default: Int): Int =
    try {
        getInt(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.longOr(key: String, default: Long): Long =
    try {
        getLong(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.floatOr(key: String, default: Float): Float =
    try {
        getFloat(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.booleanOr(key: String, default: Boolean): Boolean =
    try {
        getBoolean(key, default)
    } catch (e: ClassCastException) {
        default
    }

fun SharedPreferences.stringOrNull(key: String): String? =
    try {
        getString(key, null)
    } catch (e: ClassCastException) {
        null
    }

fun SharedPreferences.stringSetOrEmpty(key: String): Set<String> =
    try {
        getStringSet(key, null).orEmpty().toSet()
    } catch (e: ClassCastException) {
        emptySet()
    }
