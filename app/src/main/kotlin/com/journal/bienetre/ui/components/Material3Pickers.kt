package com.journal.bienetre.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalDatePickerDialog(
  initialDate: LocalDate,
  maxDate: LocalDate = LocalDate.now(),
  onConfirm: (LocalDate) -> Unit,
  onDismiss: () -> Unit,
) {
  val initialUtcMillis =
    remember(initialDate) {
      initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
  val maxUtcMillis =
    remember(maxDate) {
      maxDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
  val selectableDates =
    remember(maxUtcMillis, maxDate) {
      object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long): Boolean =
          utcTimeMillis <= maxUtcMillis

        override fun isSelectableYear(year: Int): Boolean = year <= maxDate.year
      }
    }
  val datePickerState =
    rememberDatePickerState(
      initialSelectedDateMillis = initialUtcMillis,
      yearRange = 2020..maxDate.year,
      selectableDates = selectableDates,
    )

  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = {
          val millis = datePickerState.selectedDateMillis
          if (millis != null) {
            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            onConfirm(if (picked.isAfter(maxDate)) maxDate else picked)
          }
          onDismiss()
        }
      ) {
        Text("Valider")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Annuler") }
    },
  ) {
    DatePicker(state = datePickerState)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalTimePickerDialog(
  title: String,
  initialHour: Int,
  initialMinute: Int,
  onConfirm: (Int, Int) -> Unit,
  onDismiss: () -> Unit,
) {
  var useKeyboardInput by remember { mutableStateOf(false) }
  val timePickerState =
    rememberTimePickerState(
      initialHour = initialHour.coerceIn(0, 23),
      initialMinute = initialMinute.coerceIn(0, 59),
      is24Hour = true,
    )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (useKeyboardInput) {
          TimeInput(state = timePickerState)
        } else {
          TimePicker(state = timePickerState)
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
            Text(if (useKeyboardInput) "Cadran" else "Saisie clavier")
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onConfirm(timePickerState.hour, timePickerState.minute)
          onDismiss()
        }
      ) {
        Text("Valider")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Annuler") }
    },
  )
}
