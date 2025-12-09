package com.example.pressuresensor

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PressureDatabase(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
    
    companion object {
        private const val DATABASE_NAME = "pressure_sensor.db"
        private const val DATABASE_VERSION = 1
        
        // Runs table
        const val TABLE_RUNS = "runs"
        const val COLUMN_RUN_ID = "id"
        const val COLUMN_RUN_START_TIME = "start_time"
        const val COLUMN_RUN_END_TIME = "end_time"
        const val COLUMN_RUN_NAME = "run_name"
        const val COLUMN_RUN_NOTES = "notes"
        
        // DataPoints table
        const val TABLE_DATA_POINTS = "data_points"
        const val COLUMN_POINT_ID = "id"
        const val COLUMN_POINT_RUN_ID = "run_id"
        const val COLUMN_POINT_TIMESTAMP = "timestamp"
        const val COLUMN_POINT_PRESSURE = "pressure_value"
    }
    
    override fun onCreate(db: SQLiteDatabase) {
        // Create runs table
        val createRunsTable = """
            CREATE TABLE $TABLE_RUNS (
                $COLUMN_RUN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_RUN_START_TIME INTEGER NOT NULL,
                $COLUMN_RUN_END_TIME INTEGER,
                $COLUMN_RUN_NAME TEXT,
                $COLUMN_RUN_NOTES TEXT
            )
        """.trimIndent()
        
        // Create data_points table
        val createDataPointsTable = """
            CREATE TABLE $TABLE_DATA_POINTS (
                $COLUMN_POINT_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_POINT_RUN_ID INTEGER NOT NULL,
                $COLUMN_POINT_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_POINT_PRESSURE REAL NOT NULL,
                FOREIGN KEY($COLUMN_POINT_RUN_ID) REFERENCES $TABLE_RUNS($COLUMN_RUN_ID)
            )
        """.trimIndent()
        
        // Create index for faster queries
        val createIndex = """
            CREATE INDEX idx_run_id ON $TABLE_DATA_POINTS($COLUMN_POINT_RUN_ID)
        """.trimIndent()
        
        db.execSQL(createRunsTable)
        db.execSQL(createDataPointsTable)
        db.execSQL(createIndex)
    }
    
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Handle database upgrades if you change the schema later
        db.execSQL("DROP TABLE IF EXISTS $TABLE_DATA_POINTS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_RUNS")
        onCreate(db)
    }
    
    // Insert a new run
    fun insertRun(startTime: Long, runName: String?): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_RUN_START_TIME, startTime)
            put(COLUMN_RUN_NAME, runName)
        }
        return db.insert(TABLE_RUNS, null, values)
    }
    
    // Update run end time
    fun updateRunEndTime(runId: Long, endTime: Long) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_RUN_END_TIME, endTime)
        }
        db.update(TABLE_RUNS, values, "$COLUMN_RUN_ID = ?", arrayOf(runId.toString()))
    }
    
    // Batch insert data points (with transaction for speed)
    fun insertDataPointsBatch(runId: Long, dataPoints: List<Pair<Long, Float>>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val statement = db.compileStatement(
                "INSERT INTO $TABLE_DATA_POINTS ($COLUMN_POINT_RUN_ID, $COLUMN_POINT_TIMESTAMP, $COLUMN_POINT_PRESSURE) VALUES (?, ?, ?)"
            )
            
            for ((timestamp, pressure) in dataPoints) {
                statement.clearBindings()
                statement.bindLong(1, runId)
                statement.bindLong(2, timestamp)
                statement.bindDouble(3, pressure.toDouble())
                statement.executeInsert()
            }
            
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
    
    // Get all runs
    fun getAllRuns(): List<Run> {
        val runs = mutableListOf<Run>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_RUNS,
            null,
            null,
            null,
            null,
            null,
            "$COLUMN_RUN_START_TIME DESC"
        )
        
        cursor.use {
            while (it.moveToNext()) {
                runs.add(
                    Run(
                        id = it.getLong(it.getColumnIndexOrThrow(COLUMN_RUN_ID)),
                        startTime = it.getLong(it.getColumnIndexOrThrow(COLUMN_RUN_START_TIME)),
                        endTime = if (it.isNull(it.getColumnIndexOrThrow(COLUMN_RUN_END_TIME))) null 
                                  else it.getLong(it.getColumnIndexOrThrow(COLUMN_RUN_END_TIME)),
                        runName = it.getString(it.getColumnIndexOrThrow(COLUMN_RUN_NAME)),
                        notes = it.getString(it.getColumnIndexOrThrow(COLUMN_RUN_NOTES))
                    )
                )
            }
        }
        
        return runs
    }
    
    // Get data points for a specific run
    fun getDataPointsForRun(runId: Long): List<DataPoint> {
        val dataPoints = mutableListOf<DataPoint>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_DATA_POINTS,
            null,
            "$COLUMN_POINT_RUN_ID = ?",
            arrayOf(runId.toString()),
            null,
            null,
            "$COLUMN_POINT_TIMESTAMP ASC"
        )
        
        cursor.use {
            while (it.moveToNext()) {
                dataPoints.add(
                    DataPoint(
                        id = it.getLong(it.getColumnIndexOrThrow(COLUMN_POINT_ID)),
                        runId = it.getLong(it.getColumnIndexOrThrow(COLUMN_POINT_RUN_ID)),
                        timestamp = it.getLong(it.getColumnIndexOrThrow(COLUMN_POINT_TIMESTAMP)),
                        pressure = it.getFloat(it.getColumnIndexOrThrow(COLUMN_POINT_PRESSURE))
                    )
                )
            }
        }
        
        return dataPoints
    }
    
    // Get count of data points for a run
    fun getDataPointCount(runId: Long): Int {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_DATA_POINTS WHERE $COLUMN_POINT_RUN_ID = ?",
            arrayOf(runId.toString())
        )
        cursor.use {
            if (it.moveToFirst()) {
                return it.getInt(0)
            }
        }
        return 0
    }
}

// Data classes
data class Run(
    val id: Long,
    val startTime: Long,
    val endTime: Long?,
    val runName: String?,
    val notes: String?
)

data class DataPoint(
    val id: Long,
    val runId: Long,
    val timestamp: Long,
    val pressure: Float
)
