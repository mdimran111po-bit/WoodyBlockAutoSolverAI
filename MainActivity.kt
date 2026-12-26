package com.woody.autosolver

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var projectionResult: Intent? = null
    private var projectionCode: Int = Activity.RESULT_CANCELED
    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            projectionCode = result.resultCode
            projectionResult = result.data
            val intent = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.ACTION_START
                putExtra(CaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(CaptureService.EXTRA_DATA, result.data)
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            SolverState.status.value = "Screen capture enabled. Tap SCREEN SCAN."
        } else SolverState.status.value = "Screen capture permission denied."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WoodyTheme {
                Dashboard(
                    onScreenScan = { requestCapture() },
                    onEnableAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onStart = { SolverState.status.value = "Ready. Scan the game board first." },
                    onStop = { SolverState.autoRunning.value = false; SolverState.status.value = "Stopped by user." },
                    onReset = { SolverState.lastPlan.value = emptyList(); SolverState.moves.value = 0; SolverState.status.value = "Session reset." },
                    onSolve = { solveFromCurrentBoard() },
                    onAuto = { startAuto() }
                )
            }
        }
    }

    private fun requestCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun solveFromCurrentBoard() {
        val board = SolverState.board.value
        val pieces = SolverState.pieces.value
        val plan = PuzzleSolver.solve(board, pieces)
        SolverState.lastPlan.value = plan
        SolverState.status.value = if (plan.isEmpty()) "No valid move found. Check scan or enter pieces." else "Found ${plan.size} suggested move(s)."
    }

    private fun startAuto() {
        if (!SolverAccessibilityService.isConnected) {
            SolverState.status.value = "Enable Woody Solver accessibility service, then retry."
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        SolverState.autoRunning.value = true
        solveFromCurrentBoard()
        lifecycleScope.launch {
            val plan = SolverState.lastPlan.value
            if (plan.isEmpty()) { SolverState.autoRunning.value = false; return@launch }
            // Automatic gestures are intentionally opt-in and use calibrated coordinates only.
            for ((index, move) in plan.withIndex()) {
                if (!SolverState.autoRunning.value) break
                val bounds = SolverState.calibration.value
                if (bounds == null) {
                    SolverState.status.value = "Calibration required: set board bounds before AUTO START."
                    break
                }
                val ok = SolverAccessibilityService.performDrag(
                    bounds.trayCenterX(move.pieceIndex), bounds.trayCenterY(move.pieceIndex),
                    bounds.cellCenterX(move.col), bounds.cellCenterY(move.row)
                )
                if (!ok) { SolverState.status.value = "Gesture unavailable; check accessibility permission."; break }
                SolverState.moves.value = index + 1
                SolverState.status.value = "Placed ${index + 1}/${plan.size}. Rescan after each board change for reliable play."
                kotlinx.coroutines.delay(900)
            }
            SolverState.autoRunning.value = false
            if (SolverState.status.value.startsWith("Placed")) SolverState.status.value = "Suggested sequence sent. Scan again to continue."
        }
    }
}

@Composable
private fun Dashboard(
    onScreenScan: () -> Unit, onEnableAccessibility: () -> Unit, onStart: () -> Unit,
    onStop: () -> Unit, onReset: () -> Unit, onSolve: () -> Unit, onAuto: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    var rows by remember { mutableIntStateOf(10) }
    var cols by remember { mutableIntStateOf(10) }
    var pieceText by remember { mutableStateOf("111,010,010;110,011;111,100") }
    val status by SolverState.status.collectAsState()
    val moves by SolverState.moves.collectAsState()
    val plan by SolverState.lastPlan.collectAsState()
    val board by SolverState.board.collectAsState()

    Scaffold(containerColor = Color(0xFF0B1018), bottomBar = {
        NavigationBar(containerColor = Color(0xFF111A27)) {
            NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Dashboard, null) }, label = { Text("Control") })
            NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.GridOn, null) }, label = { Text("Board") })
            NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Setup") })
        }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Spacer(Modifier.height(14.dp))
                Text("WOODY BLOCK", color = Color(0xFF7CE7C2), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Auto Solver AI", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text("Scan • Plan • Play", color = Color(0xFF9AA9BC))
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF162232)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FiberManualRecord, null, tint = if (SolverState.autoRunning.collectAsState().value) Color(0xFFFFB454) else Color(0xFF7CE7C2), modifier = Modifier.size(10.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("LIVE STATUS", color = Color(0xFF9AA9BC), style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.weight(1f))
                            Text("Moves: $moves", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Text(status, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                        if (plan.isNotEmpty()) Text("${plan.size} candidate placements calculated", color = Color(0xFF7CE7C2))
                    }
                }
            }
            if (tab == 0) {
                item { Text("CONTROL PANEL", color = Color(0xFF9AA9BC), style = MaterialTheme.typography.labelLarge) }
                item { ActionButton("SCREEN SCAN", "Capture current game screen", Icons.Default.CameraAlt, onScreenScan, true) }
                item { ActionButton("AUTO SOLVE", "Calculate a high-scoring sequence", Icons.Default.Psychology, onSolve) }
                item { ActionButton("AUTO START", "Send drag gestures (requires calibration)", Icons.Default.PlayArrow, onAuto, true) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onStart, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Start, null); Text(" START") }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Stop, null); Text(" STOP") }
                        OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Refresh, null); Text(" RESET") }
                    }
                }
                item { Text("Permissions are requested only when you start screen capture or open Accessibility settings.", color = Color(0xFF9AA9BC), style = MaterialTheme.typography.bodySmall) }
            } else if (tab == 1) {
                item { Text("BOARD PREVIEW (10 × 10)", color = Color(0xFF9AA9BC)) }
                item { BoardPreview(board) }
                item { Text("The current release exposes the solver engine and manual board model. Screen pixels are captured, but automatic game-specific grid recognition requires per-device calibration.", color = Color(0xFF9AA9BC)) }
            } else {
                item { Text("SETUP & PERMISSIONS", color = Color(0xFF9AA9BC)) }
                item { ActionButton("ENABLE ACCESSIBILITY", "Allow authorized drag gestures", Icons.Default.TouchApp, onEnableAccessibility) }
                item {
                    OutlinedTextField(value = pieceText, onValueChange = { pieceText = it }, label = { Text("Piece shapes (rows separated by commas; pieces by ;)") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                    Text("Example: 111,010,010;110,011;111,100", color = Color(0xFF9AA9BC), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = {
                        val parsed = pieceText.split(";").mapNotNull { parsePiece(it) }
                        SolverState.pieces.value = parsed
                        SolverState.status.value = "Loaded ${parsed.size} piece shapes."
                    }, modifier = Modifier.fillMaxWidth()) { Text("LOAD PIECES") }
                }
                item { Text("Calibration: board/tray coordinates are intentionally not guessed. Configure Calibration in source or add an in-app calibration screen for your device/game version.", color = Color(0xFFFFC46B)) }
            }
            item { Spacer(Modifier.height(22.dp)) }
        }
    }
}

@Composable private fun ActionButton(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit, primary: Boolean = false) {
    Button(onClick = action, modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp), shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (primary) Color(0xFF176B59) else Color(0xFF1A293B))) {
        Icon(icon, null); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8C7D8)) }
        Icon(Icons.Default.ChevronRight, null)
    }
}

@Composable private fun BoardPreview(board: Array<BooleanArray>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        for (r in 0 until 10) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (c in 0 until 10) Box(Modifier.weight(1f).aspectRatio(1f).background(if (board[r][c]) Color(0xFF4E9D86) else Color(0xFF202C3B), RoundedCornerShape(3.dp)))
        }
    }
}

private fun parsePiece(raw: String): Piece? = try {
    val lines = raw.trim().split(",")
    val cells = mutableListOf<Cell>()
    lines.forEachIndexed { r, line -> line.forEachIndexed { c, ch -> if (ch == '1') cells.add(Cell(r, c)) } }
    if (cells.isEmpty()) null else Piece(cells)
} catch (_: Exception) { null }

@Composable private fun WoodyTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(primary = Color(0xFF7CE7C2), secondary = Color(0xFF70B8FF), background = Color(0xFF0B1018), surface = Color(0xFF162232))
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
