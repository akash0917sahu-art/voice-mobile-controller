package com.voicemobile.controller.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.voicemobile.controller.domain.parser.ContactEntry
import com.voicemobile.controller.domain.parser.ContactMatcher

class ContactResolver(context: Context) {

    private val appContext = context.applicationContext

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun findContact(query: String): ContactEntry? {
        if (!hasContactsPermission()) return null
        val contacts = loadPhoneContacts()
        return ContactMatcher.findBestMatch(query, contacts)
    }

    fun findContacts(query: String): List<ContactEntry> {
        if (!hasContactsPermission()) return emptyList()
        val contacts = loadPhoneContacts()
        return ContactMatcher.findAllMatches(query, contacts)
    }

    private fun loadPhoneContacts(): List<ContactEntry> {
        val list = mutableListOf<ContactEntry>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"

        try {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex)?.trim().orEmpty() else ""
                    val number = if (numberIndex >= 0) cursor.getString(numberIndex)?.trim().orEmpty() else ""
                    if (name.isNotEmpty() && number.isNotEmpty()) {
                        list.add(ContactEntry(displayName = name, phoneNumber = number))
                    }
                }
            }
        } catch (_: SecurityException) {
            return emptyList()
        }
        return list.distinctBy { "${it.displayName.lowercase()}|${normalizeDigits(it.phoneNumber)}" }
    }

    companion object {
        fun normalizeDigits(phone: String): String {
            return phone.replace(Regex("""[^\d+]"""), "")
        }

        /**
         * Formats a phone number for wa.me deep links (digits only, adding India country code
         * 91 when a standard 10-digit local number is provided without a country prefix).
         */
        fun toWhatsAppDigits(phone: String): String {
            val digitsOnly = phone.replace(Regex("""[^\d]"""), "")
            return when {
                digitsOnly.startsWith("0") && digitsOnly.length == 11 -> "91${digitsOnly.drop(1)}"
                digitsOnly.length == 10 -> "91$digitsOnly"
                else -> digitsOnly
            }
        }
    }
}
