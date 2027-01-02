package __PKG__

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).notes()
        setContent { MaterialTheme { NotesScreen(dao) } }
    }
}

@Composable
private fun NotesScreen(dao: NoteDao) {
    val notes by dao.all().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = text.isNotBlank(), onClick = {
            val note = Note(text = text)
            text = ""
            scope.launch { dao.insert(note) }
        }) { Text("Simpan") }
        LazyColumn { items(notes, key = { it.id }) { Text(it.text, Modifier.padding(vertical = 8.dp)) } }
    }
}
