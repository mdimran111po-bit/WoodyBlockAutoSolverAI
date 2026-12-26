package com.woody.autosolver

import kotlinx.coroutines.flow.MutableStateFlow

data class Cell(val row: Int, val col: Int)
data class Piece(val cells: List<Cell>) {
    val height get() = (cells.maxOfOrNull { it.row } ?: 0) + 1
    val width get() = (cells.maxOfOrNull { it.col } ?: 0) + 1
}
data class Move(val pieceIndex: Int, val row: Int, val col: Int, val score: Int)
data class Calibration(val left: Float, val top: Float, val cellSize: Float, val trayY: Float, val trayXs: List<Float>) {
    fun cellCenterX(col: Int) = left + (col + .5f) * cellSize
    fun cellCenterY(row: Int) = top + (row + .5f) * cellSize
    fun trayCenterX(index: Int) = trayXs.getOrElse(index) { trayXs.lastOrNull() ?: 0f }
    fun trayCenterY(index: Int) = trayY
}

object SolverState {
    val status = MutableStateFlow("Waiting for setup.")
    val moves = MutableStateFlow(0)
    val autoRunning = MutableStateFlow(false)
    val board = MutableStateFlow(Array(10) { BooleanArray(10) })
    val pieces = MutableStateFlow(listOf(
        Piece(listOf(Cell(0,0), Cell(0,1), Cell(0,2))),
        Piece(listOf(Cell(0,0), Cell(1,0), Cell(1,1))),
        Piece(listOf(Cell(0,0), Cell(0,1), Cell(1,0), Cell(1,1)))
    ))
    val lastPlan = MutableStateFlow<List<Move>>(emptyList())
    // Deliberately null until the user/device-specific board and tray geometry are calibrated.
    val calibration = MutableStateFlow<Calibration?>(null)
}

object PuzzleSolver {
    private const val N = 10

    /** Searches all legal placements for the supplied pieces, applying line clears after each placement.
     * Uses bounded beam search so it remains responsive on a phone. Score rewards clears and open space.
     */
    fun solve(initial: Array<BooleanArray>, pieces: List<Piece>, beamWidth: Int = 180): List<Move> {
        if (pieces.isEmpty()) return emptyList()
        data class Node(val board: Array<BooleanArray>, val remaining: List<Int>, val moves: List<Move>, val score: Int)
        var beam = listOf(Node(copy(initial), pieces.indices.toList(), emptyList(), 0))
        repeat(pieces.size.coerceAtMost(3)) {
            val candidates = mutableListOf<Node>()
            for (node in beam) for (idx in node.remaining) {
                val piece = pieces[idx]
                for (r in 0..(N - piece.height).coerceAtLeast(-1)) for (c in 0..(N - piece.width).coerceAtLeast(-1)) {
                    if (!fits(node.board, piece, r, c)) continue
                    val next = copy(node.board)
                    piece.cells.forEach { next[r + it.row][c + it.col] = true }
                    val cleared = clearLines(next)
                    val heuristic = evaluate(next)
                    val moveScore = cleared * 1000 + heuristic
                    candidates.add(Node(next, node.remaining - idx, node.moves + Move(idx, r, c, moveScore), node.score + moveScore))
                }
            }
            if (candidates.isEmpty()) return@repeat
            beam = candidates.sortedByDescending { it.score }.take(beamWidth)
        }
        return beam.maxByOrNull { it.score }?.moves ?: emptyList()
    }

    private fun fits(board: Array<BooleanArray>, piece: Piece, r: Int, c: Int) =
        piece.cells.all { !board[r + it.row][c + it.col] }

    private fun clearLines(board: Array<BooleanArray>): Int {
        val fullRows = (0 until N).filter { r -> (0 until N).all { c -> board[r][c] } }
        val fullCols = (0 until N).filter { c -> (0 until N).all { r -> board[r][c] } }
        fullRows.forEach { r -> for (c in 0 until N) board[r][c] = false }
        fullCols.forEach { c -> for (r in 0 until N) board[r][c] = false }
        return fullRows.size + fullCols.size
    }

    private fun evaluate(board: Array<BooleanArray>): Int {
        val occupied = board.sumOf { row -> row.count { it } }
        val empty = N * N - occupied
        var holes = 0
        for (r in 0 until N - 1) for (c in 0 until N - 1)
            if (!board[r][c] && board[r+1][c] && board[r][c+1] && board[r+1][c+1]) holes++
        return empty - holes * 4
    }
    private fun copy(board: Array<BooleanArray>) = Array(N) { board[it].copyOf() }
}
