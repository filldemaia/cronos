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
    StationImagePicker(state, onChange, "Logotip (opcional)", "Tria una imatge", null)
}

@Composable
fun StationArtworkPicker(state: Uri?, onChange: (Uri?) -> Unit) {
    StationImagePicker(state, onChange, "Portada horitzontal (opcional)", "Tria una portada", "Recomanem 16:9. Visible al reproductor i als controls multimèdia del sistema.")
}

@Composable
private fun StationImagePicker(state: Uri?, onChange: (Uri?) -> Unit, label: String, prompt: String, hint: String?) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onChange(uri)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (state == null) prompt else "Canvia la imatge")
        }
        if (state != null) {
            Text("Imatge seleccionada", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onChange(null) }) { Text("Treu la imatge") }
        }
    }
}
