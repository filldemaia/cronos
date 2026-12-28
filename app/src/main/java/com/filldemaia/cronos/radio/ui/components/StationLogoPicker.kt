package com.filldemaia.cronos.radio.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The document chooser grants access only to the image selected by the user. */
@Composable
fun StationLogoPicker(state: Uri?, onChange: (Uri?) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onChange(uri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Logotip (opcional)", style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (state == null) "Tria una imatge" else "Canvia la imatge")
        }
        if (state != null) {
            Text("Imatge seleccionada", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onChange(null) }) { Text("Treu la imatge") }
        }
    }
}
