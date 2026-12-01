package eg.civil.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun BeamScreen() {
    var mu by remember { mutableStateOf("150") }
    var result by remember { mutableStateOf("") }
    MaterialTheme {
        Column(Modifier.padding(16.dp)) {
            Text("Beam design")
            OutlinedTextField(value = mu, onValueChange = { mu = it }, label = { Text("Mu (kN.m)") })
            Button(onClick = {
                val m = mu.toDoubleOrNull() ?: 0.0
                result = "As = " + (m * 1e6 / (400.0 / 1.15 * 0.826 * 550.0)).toInt() + " mm2"
            }) { Text("Design") }
            Text(result)
        }
    }
}
