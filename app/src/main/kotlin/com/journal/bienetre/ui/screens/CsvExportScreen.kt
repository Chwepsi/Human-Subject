package com.journal.bienetre.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
fun CsvExportScreen(
  uiState: JournalUiState,
  onSetDelimiter: (CsvDelimiter) -> Unit,
  onToggleIncludeMetadata: () -> Unit,
  onPrepareShareFile: suspend () -> File,
  onImportCsvContent: suspend (String) -> Int,
  onShowMessage: (String) -> Unit,
  onNavigateBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(uiState.csvText.toByteArray(Charsets.UTF_8))
          }
        }
          .onSuccess { onShowMessage("Fichier CSV enregistré avec succès") }
          .onFailure { onShowMessage("Erreur lors de l'enregistrement du CSV") }
      }
    }

  val openDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
      if (uri != null) {
        scope.launch {
          runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
              it.readText()
            } ?: ""
          }
            .onSuccess { content ->
              val count = onImportCsvContent(content)
              if (count > 0) onShowMessage("$count journée(s) importée(s) depuis le CSV")
              else onShowMessage("Aucune entrée valide détectée dans ce fichier")
            }
            .onFailure { onShowMessage("Impossible de lire ce fichier CSV") }
        }
      }
    }

  val totalColumns =
    2 + uiState.activeCsvColumns.size + (if (uiState.includeMetadataInCsv) 6 else 0)

  Column(modifier = modifier.fillMaxSize()) {
    if (onNavigateBack != null) {
      androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = onNavigateBack) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Retour",
              )
            }
            Text(
              text = "Aperçu CSV & Tableau",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column {
                Text(
                  text = "Exporter & Importer le CSV",
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "${uiState.entriesByDate.size} journée(s) · $totalColumns colonnes",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Medium,
                )
              }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Séparateur de colonnes",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CsvDelimiter.entries.forEach { delim ->
                  FilterChip(
                    selected = uiState.delimiter == delim,
                    onClick = { onSetDelimiter(delim) },
                    label = { Text(delim.shortLabel) },
                  )
                }
              }
              FilterChip(
                selected = uiState.includeMetadataInCsv,
                onClick = onToggleIncludeMetadata,
                label = { Text("Colonnes paradata (_meta)") },
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  saveDocumentLauncher.launch("journal_bien_etre_${LocalDate.now()}.csv")
                },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
              ) {
                Text("Enregistrer", maxLines = 1)
              }

              FilledTonalButton(
                onClick = {
                  scope.launch {
                    runCatching {
                      val file = onPrepareShareFile()
                      val uri =
                        FileProvider.getUriForFile(
                          context,
                          "${context.packageName}.fileprovider",
                          file,
                        )
                      val intent =
                        Intent(Intent.ACTION_SEND).apply {
                          type = "text/csv"
                          putExtra(Intent.EXTRA_STREAM, uri)
                          putExtra(Intent.EXTRA_SUBJECT, "Journal Bien-Être CSV")
                          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                      context.startActivity(Intent.createChooser(intent, "Partager le CSV"))
                    }
                      .onFailure { onShowMessage("Impossible d'ouvrir le partage") }
                  }
                },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
              ) {
                Icon(imageVector = Icons.Filled.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Partager", maxLines = 1)
              }

              OutlinedButton(
                onClick = {
                  val clipboard =
                    context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  clipboard.setPrimaryClip(ClipData.newPlainText("Journal CSV", uiState.csvText))
                  onShowMessage("CSV copié dans le presse-papiers")
                },
                modifier = Modifier.weight(1f).height(48.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
              ) {
                Text("Copier", maxLines = 1)
              }
            }

            OutlinedButton(
              onClick = { openDocumentLauncher.launch(arrayOf("text/*", "text/csv", "*/*")) },
              modifier = Modifier.fillMaxWidth().height(46.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("Importer un fichier CSV")
            }
          }
        }
      }

      item {
        CsvTablePreviewCard(
          columns = uiState.activeCsvColumns,
          entries = uiState.entriesByDate.values.sortedBy { it.date },
        )
      }
      item { RawCsvCard(csvText = uiState.csvText) }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun CsvTablePreviewCard(
  columns: List<Criterion>,
  entries: List<DailyEntry>,
) {
  val scrollState = rememberScrollState()
  val previewEntries = remember(entries) { entries.takeLast(20) }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Tableau lisible",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        if (entries.size > previewEntries.size) {
          Text(
            text = "${previewEntries.size} dernières / ${entries.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (entries.isEmpty()) {
        Text(
          text = "Ajoutez votre première journée dans l'onglet Journal pour remplir le tableau.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        Column(modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState)) {
          Row(
            modifier =
              Modifier.background(MaterialTheme.colorScheme.primaryContainer)
                .padding(vertical = 8.dp, horizontal = 6.dp)
          ) {
            TableCell(text = "date", widthDp = 104, isHeader = true)
            columns.forEach { col ->
              TableCell(text = col.id, widthDp = 118, isHeader = true)
            }
            TableCell(text = "commentaire", widthDp = 170, isHeader = true)
          }

          previewEntries.forEachIndexed { index, entry ->
            val rowBg =
              if (index % 2 == 0) MaterialTheme.colorScheme.surface
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            Row(
              modifier = Modifier.background(rowBg).padding(vertical = 8.dp, horizontal = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TableCell(text = entry.date, widthDp = 104, isHeader = false)
              columns.forEach { col ->
                val raw = entry.values[col.id]
                val display =
                  if (raw == null) "—" else ValueFormatters.formatForDisplay(col, raw)
                TableCell(
                  text = display,
                  widthDp = 118,
                  isHeader = false,
                  center = true,
                )
              }
              TableCell(
                text = entry.comment.ifBlank { "—" },
                widthDp = 170,
                isHeader = false,
              )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
          }
        }
      }
    }
  }
}

@Composable
private fun TableCell(
  text: String,
  widthDp: Int,
  isHeader: Boolean,
  center: Boolean = false,
) {
  Text(
    text = text,
    style =
      if (isHeader) MaterialTheme.typography.labelMedium
      else MaterialTheme.typography.bodySmall,
    fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
    fontFamily = FontFamily.Monospace,
    textAlign = if (center) TextAlign.Center else TextAlign.Start,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.width(widthDp.dp).padding(horizontal = 4.dp),
  )
}

@Composable
private fun RawCsvCard(csvText: String) {
  val lines = remember(csvText) { csvText.trimEnd().lines() }
  val previewText =
    remember(lines) {
      if (lines.size <= 16) lines.joinToString("\n")
      else (listOf(lines.first(), "... (${lines.size - 16} lignes masquées)") + lines.takeLast(14))
        .joinToString("\n")
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Texte CSV brut",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Text(
          text = previewText,
          style = MaterialTheme.typography.bodySmall,
          fontFamily = FontFamily.Monospace,
        )
      }
    }
  }
}
