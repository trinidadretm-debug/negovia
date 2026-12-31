package com.negovia.app.domain

import java.text.Normalizer

object Validation {
    private fun digits(s: String) = s.filter { it.isDigit() }

    /** RNC de 9 dígitos o cédula de 11, con o sin guiones. */
    fun isTaxId(s: String) = s.all { it.isDigit() || it == '-' || it == ' ' } && digits(s).length in listOf(9, 11)

    fun isPhone(s: String) = s.trim().matches(Regex("""\+?[\d\s().-]+""")) &&
        digits(s).length in if (s.trim().startsWith("+")) 8..15 else 10..11

    fun isEmail(s: String) = s.trim().matches(Regex("""[^\s@,;<>]+@[^\s@,;<>.]+(\.[^\s@,;<>.]+)+"""))

    /** 000-00000-0 para RNC y 000-0000000-0 para cédula; cualquier otra cosa se deja igual. */
    fun formatTaxId(s: String): String {
        val d = digits(s)
        return when (d.length) {
            9 -> "${d.take(3)}-${d.substring(3, 8)}-${d.last()}"
            11 -> "${d.take(3)}-${d.substring(3, 10)}-${d.last()}"
            else -> s.trim()
        }
    }

    fun isCedula(s: String) = digits(s).length == 11

    fun formatPhone(s: String): String {
        val d = digits(s)
        return if (!s.trim().startsWith("+") && d.length == 10) "${d.take(3)}-${d.substring(3, 6)}-${d.takeLast(4)}" else s.trim()
    }

    /** Clave para comparar nombres sin distinguir mayúsculas, tildes ni espacios repetidos. */
    fun nameKey(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFD)
        .replace(Regex("""\p{Mn}+"""), "").lowercase().replace(Regex("""\s+"""), " ")
}

object MessageTemplate {
    private val aliases = mapOf(
        "cliente" to listOf("cliente", "client"),
        "numero" to listOf("numero", "número", "number"),
        "total" to listOf("total"),
        "vencimiento" to listOf("vencimiento", "due"),
    )

    /** El tramo de la frase que habla del vencimiento, desde la coma anterior: ", con vencimiento el {vencimiento}". */
    private val duePart = Regex(""" *[,;(]?[^,;.()\n{}]*\{\s*(vencimiento|due)\s*\}\)?""", RegexOption.IGNORE_CASE)

    private val clientPart = Regex(""" *,? *\{\s*(cliente|client)\s*\}""", RegexOption.IGNORE_CASE)

    /** Con [client] vacío (cliente ocasional) el saludo queda en "Hola.". Con [due] vacío (factura sin vencimiento) se quita esa parte del mensaje, también si lo editó el usuario. */
    fun fill(template: String, client: String, number: String, total: String, due: String): String {
        val values = mapOf("cliente" to client, "numero" to number, "total" to total, "vencimiento" to due)
        val lookup = aliases.flatMap { (key, names) -> names.map { it to values.getValue(key) } }.toMap()
        // Una sola pasada: si el nombre del cliente contiene "{total}", no se vuelve a sustituir.
        return Regex("""\{([^{}]+)\}""").replace(template.let { if (due.isEmpty()) it.replace(duePart, "") else it }.let { if (client.isEmpty()) it.replace(clientPart, "") else it }) { m -> lookup[m.groupValues[1].trim().lowercase()] ?: m.value }
    }
}
