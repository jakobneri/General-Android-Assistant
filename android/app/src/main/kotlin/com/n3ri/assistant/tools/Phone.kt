package com.n3ri.assistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager

data class PhoneNumber(val name: String, val number: String, val kind: String, val international: String?)

val callStart = Tool(
    name = "call_start",
    title = "Anrufen",
    description = "Ruft einen Kontakt oder eine Nummer an. Der Nutzer bestätigt den Anruf auf dem Handy.",
    mode = Mode.ASK,
    alwaysAsks = true,
    parameters = parameters(
        "contact" to parameter("string", "Name aus den Kontakten oder eine Telefonnummer"),
        "kind" to parameter("string", "Nur bei mehreren Nummern: Art wie „Mobil“ oder die letzten Ziffern"),
    ),
    required = listOf("contact"),
) { (context, arguments, confirm) ->
    context.demand(Manifest.permission.CALL_PHONE, "Anrufe")
    val wanted = arguments.need("contact")
    val target = if (isNumber(wanted)) {
        PhoneNumber(wanted, wanted, "", null)
    } else {
        chooseNumber(contacts(context), wanted, arguments.text("kind"))
    }
    val spoken = if (target.name == target.number) target.number else "${target.name} (${target.kind}, ${target.number})"
    confirm(spoken)
    call(context, target.number)
    "Der Anruf an ${target.name} startet."
}

@SuppressLint("MissingPermission") // checked by the caller
private fun call(context: Context, number: String) =
    context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), null)

/** Digits only, so that nobody can send a control code to the phone network. */
internal fun isNumber(text: String) = Regex("\\+?[0-9][0-9 /()-]{2,}").matches(text)

internal fun contacts(context: Context): List<PhoneNumber> {
    context.demand(Manifest.permission.READ_CONTACTS, "Kontakte")
    val columns = arrayOf(Phone.DISPLAY_NAME_PRIMARY, Phone.NUMBER, Phone.NORMALIZED_NUMBER, Phone.TYPE, Phone.LABEL)
    return context.contentResolver.query(Phone.CONTENT_URI, columns, null, null, null)?.use { row ->
        generateSequence { if (row.moveToNext()) row else null }.mapNotNull {
            val name = it.getString(0) ?: return@mapNotNull null
            val number = it.getString(1) ?: return@mapNotNull null
            PhoneNumber(name, number, Phone.getTypeLabel(context.resources, it.getInt(3), it.getString(4)).toString(), it.getString(2))
        }.toList()
    }.orEmpty()
}

internal fun chooseNumber(all: List<PhoneNumber>, wanted: String, kind: String?): PhoneNumber {
    val name = matchOne(all.map { it.name }.distinct(), wanted, "Einen Kontakt", secret = true) { it }
    val numbers = all.filter { it.name == name }.distinctBy { it.international ?: it.number.filter(Char::isDigit) }
    val fitting = if (kind == null) {
        numbers
    } else {
        val digits = kind.filter(Char::isDigit)
        numbers.filter { it.kind.equals(kind, ignoreCase = true) || digits.isNotEmpty() && it.number.filter(Char::isDigit).endsWith(digits) }
    }
    if (fitting.size == 1) return fitting.single()
    val choices = numbers.joinToString { "${it.kind} mit den Endziffern ${it.number.filter(Char::isDigit).takeLast(3)}" }
    throw ToolProblem("$name hat mehrere Nummern: $choices. Frag, welche gemeint ist.")
}

internal fun Context.demand(permission: String, name: String) {
    if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
        throw ToolProblem("In der App „Assistant“ fehlt die Berechtigung für $name.")
    }
}
