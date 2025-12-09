package com.example.pressuresensor

import android.os.Bundle
import android.os.Environment
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RunsListActivity : AppCompatActivity() {
    private lateinit var database: PressureDatabase
    private lateinit var listView: ListView
    private lateinit var backButton: Button
    private lateinit var runsCountText: TextView
    private var runs = listOf<Run>()
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_runs_list)
        
        database = PressureDatabase(this)
        listView = findViewById(R.id.runsListView)
        backButton = findViewById(R.id.backButton)
        runsCountText = findViewById(R.id.runsCountText)
        
        backButton.setOnClickListener {
            finish()
        }
        
        loadRuns()
    }
    
    private fun loadRuns() {
        runs = database.getAllRuns()
        runsCountText.text = "Total runs: ${runs.size}"
        
        val runDescriptions = runs.map { run ->
            val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault())
            val startDate = dateFormat.format(Date(run.startTime))
            val duration = if (run.endTime != null) {
                val durationMs = run.endTime - run.startTime
                val seconds = durationMs / 1000
                val minutes = seconds / 60
                val remainingSeconds = seconds % 60
                "${minutes}m ${remainingSeconds}s"
            } else {
                "In progress"
            }
            val pointCount = database.getDataPointCount(run.id)
            
            "${run.runName ?: "Run ${run.id}"}\n$startDate\nDuration: $duration | Points: $pointCount"
        }
        
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, runDescriptions)
        listView.adapter = adapter
        
        listView.setOnItemClickListener { _, _, position, _ ->
            showRunOptions(runs[position])
        }
    }
    
    private fun showRunOptions(run: Run) {
        val options = arrayOf("Export to CSV", "View Details", "Delete Run")
        
        AlertDialog.Builder(this)
            .setTitle(run.runName ?: "Run ${run.id}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> exportRunToCSV(run)
                    1 -> showRunDetails(run)
                    2 -> deleteRun(run)
                }
            }
            .show()
    }
    
    private fun exportRunToCSV(run: Run) {
        try {
            // Get external storage directory
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val fileName = "pressure_run_${run.id}_${System.currentTimeMillis()}.csv"
            val file = File(downloadsDir, fileName)
            
            // Get data points
            val dataPoints = database.getDataPointsForRun(run.id)
            
            // Write CSV
            FileWriter(file).use { writer ->
                // Header
                writer.append("timestamp_ms,pressure\n")
                
                // Data
                for (point in dataPoints) {
                    writer.append("${point.timestamp},${point.pressure}\n")
                }
            }
            
            Toast.makeText(
                this,
                "Exported ${dataPoints.size} points to $fileName",
                Toast.LENGTH_LONG
            ).show()
            
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
    private fun showRunDetails(run: Run) {
        val dataPoints = database.getDataPointsForRun(run.id)
        val dateFormat = SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault())
        
        val duration = if (run.endTime != null) {
            val durationMs = run.endTime - run.startTime
            val seconds = durationMs / 1000
            val minutes = seconds / 60
            val remainingSeconds = seconds % 60
            "${minutes}m ${remainingSeconds}s"
        } else {
            "In progress"
        }
        
        val avgPressure = if (dataPoints.isNotEmpty()) {
            dataPoints.map { it.pressure }.average()
        } else 0.0
        
        val maxPressure = dataPoints.maxOfOrNull { it.pressure } ?: 0f
        val minPressure = dataPoints.minOfOrNull { it.pressure } ?: 0f
        
        val details = """
            Run ID: ${run.id}
            Start: ${dateFormat.format(Date(run.startTime))}
            End: ${if (run.endTime != null) dateFormat.format(Date(run.endTime)) else "N/A"}
            Duration: $duration
            
            Data Points: ${dataPoints.size}
            Avg Pressure: ${"%.2f".format(avgPressure)}
            Max Pressure: ${"%.2f".format(maxPressure)}
            Min Pressure: ${"%.2f".format(minPressure)}
        """.trimIndent()
        
        AlertDialog.Builder(this)
            .setTitle(run.runName ?: "Run ${run.id}")
            .setMessage(details)
            .setPositiveButton("OK", null)
            .show()
    }
    
    private fun deleteRun(run: Run) {
        AlertDialog.Builder(this)
            .setTitle("Delete Run?")
            .setMessage("This will permanently delete this run and all its data points.")
            .setPositiveButton("Delete") { _, _ ->
                // Delete data points first
                val db = database.writableDatabase
                db.delete(
                    PressureDatabase.TABLE_DATA_POINTS,
                    "${PressureDatabase.COLUMN_POINT_RUN_ID} = ?",
                    arrayOf(run.id.toString())
                )
                
                // Delete run
                db.delete(
                    PressureDatabase.TABLE_RUNS,
                    "${PressureDatabase.COLUMN_RUN_ID} = ?",
                    arrayOf(run.id.toString())
                )
                
                Toast.makeText(this, "Run deleted", Toast.LENGTH_SHORT).show()
                loadRuns() // Refresh list
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        database.close()
    }
}
