package com.negovia.app.i18n

import com.negovia.app.data.ClientData
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import com.negovia.app.R
import com.negovia.app.data.db.CategoryEntity
import com.negovia.app.data.db.PaymentMethodEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val ES = "es"
const val EN = "en"

private val esDo: Locale = Locale.forLanguageTag("es-DO")
fun localeFor(language: String): Locale = if (language == EN) Locale.US else esDo

/** Contexto con los textos en otro idioma, para documentos que no siguen el idioma de la app. */
fun Context.localized(language: String): Context =
    createConfigurationContext(Configuration(resources.configuration).apply { setLocale(localeFor(language)) })

/** Idioma de los textos que se están mostrando de verdad ("es" salvo que haya traducción al inglés activa). */
val Resources.language: String get() = getString(R.string.lang_code)

/** Fechas y horas con el formato local: 30/12/2026, 4:15 p. m. en español; Dec 30, 2026, 4:15 PM en inglés. */
class Dates(private val language: String) {
    private val locale = localeFor(language)
    private val en = language == EN
    /** Crear un formato cuesta más que usarlo, y las listas lo piden en cada fila. */
    private val formats = java.util.concurrent.ConcurrentHashMap<String, DateTimeFormatter>()
    private fun f(pattern: String) = formats.getOrPut(pattern) { DateTimeFormatter.ofPattern(pattern, locale) }

    fun numeric(d: LocalDate): String = d.format(f(if (en) "MM/dd/yyyy" else "dd/MM/yyyy"))
    fun short(d: LocalDate): String = d.format(f(if (en) "MMM d" else "d MMM")).replace(".", "")
    fun medium(d: LocalDate): String = d.format(f(if (en) "MMM d, yyyy" else "d MMM yyyy")).replace(".", "")
    fun long(d: LocalDate): String = d.format(f(if (en) "MMMM d, yyyy" else "d 'de' MMMM 'de' yyyy"))
    fun month(d: LocalDate): String = d.format(f("LLLL yyyy")).replaceFirstChar { it.titlecase(locale) }
    fun time(t: LocalTime): String {
        val hour = if (t.hour % 12 == 0) 12 else t.hour % 12
        val half = if (en) (if (t.hour < 12) "AM" else "PM") else (if (t.hour < 12) "a. m." else "p. m.")
        return "%d:%02d %s".format(Locale.US, hour, t.minute, half)
    }
    fun dateTime(millis: Long): String {
        val z = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return (if (en) medium(z.toLocalDate()) else numeric(z.toLocalDate())) + ", " + time(z.toLocalTime())
    }
}

object Builtin {
    val categories = mapOf(
        "materials" to R.string.cat_materials, "transport" to R.string.cat_transport, "utilities" to R.string.cat_utilities,
        "payroll" to R.string.cat_payroll, "rent" to R.string.cat_rent, "other" to R.string.cat_other,
        "services" to R.string.cat_services, "sales" to R.string.cat_sales, "advance" to R.string.cat_advance,
    )
    val methods = mapOf(
        "cash" to R.string.method_cash, "transfer" to R.string.method_transfer,
        "card" to R.string.method_card, "check" to R.string.method_check,
    )
}

fun Resources.clientName(c: ClientData): String = if (c.autoName) getString(R.string.walk_in) else c.name
fun Resources.categoryName(c: CategoryEntity): String = c.builtin?.let(Builtin.categories::get)?.let(::getString) ?: c.name
fun Resources.methodName(builtin: String?, name: String): String = builtin?.let(Builtin.methods::get)?.let(::getString) ?: name
fun Resources.methodName(m: PaymentMethodEntity): String = methodName(m.builtin, m.name)
