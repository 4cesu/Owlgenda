package com.owlgenda.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

enum class ThemeChoice(val label: String) { Phone("Same as phone"), Light("Light"), Dark("Dark") }

/** Choices and notes that belong to this phone. They never sync and aren't in the backup file. */
@Serializable
data class Device(
    val welcomed: Boolean = false,
    val theme: ThemeChoice = ThemeChoice.Phone,
    val calendarOn: Boolean = false,
    /** The calendar that gets the due dates. */
    val calendarId: Long? = null,
    /** The calendars whose events are shown. */
    val shownCalendars: Set<Long> = emptySet(),
    /** Reminders up to this moment have been handled. */
    val remindedUntil: String? = null,
    /** The last day of the busy stretch the user already heard about. */
    val busyUntil: String? = null,
    val noticedVersion: String? = null,
    val laterVersion: String? = null,
)

class DeviceStore(context: Context) {
    private val file = context.getSharedPreferences("device", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Device> = _state.asStateFlow()

    private fun read() = try {
        file.getString("device", null)?.let { AppJson.decodeFromString<Device>(it) } ?: Device()
    } catch (_: SerializationException) {
        Device()
    }

    @Synchronized
    fun change(edit: (Device) -> Device) {
        val next = edit(_state.value)
        _state.value = next
        file.edit { putString("device", AppJson.encodeToString(next)) }
    }
}
