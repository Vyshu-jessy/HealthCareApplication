//package com.fedflaee.smarthealth.utils
//
//import android.content.Context
//import android.util.Log
//import com.fedflaee.smarthealth.model.HealthPayload
//import org.json.JSONArray
//import org.json.JSONObject
//import java.io.File
//import java.io.FileWriter
//
//
//object LocalDatasetManager {
//
//    private const val TAG = "LocalDatasetManager"
//    private const val FILE_NAME = "local_training_dataset.json"
//
//    private fun getDatasetFile(context: Context): File {
//        val dir = context.getExternalFilesDir(null)
//            ?: throw Exception("External storage not available")
//        return File(dir, FILE_NAME)
//    }
//
//    fun saveVitals(
//        context: Context,
//        payload: HealthPayload
//    ) {
//        try {
//
//            val file = getDatasetFile(context)
//
//            val jsonArray =
//                if (file.exists()) {
//                    val text = file.readText()
//                    if (text.isEmpty()) JSONArray()
//                    else JSONArray(text)
//                } else {
//                    JSONArray()
//                }
//
//            val json = JSONObject()
//
//            json.put("timestamp", payload.timestamp)
//            json.put("heart_rate", payload.heartRate)
//            json.put("spo2", payload.spo2)
//            json.put("temperature", payload.temperature)
//            json.put("respiratory_rate", payload.respiratoryRate)
//            json.put("systolic_bp", payload.systolicBP)
//            json.put("diastolic_bp", payload.diastolicBP)
//            json.put("status", payload.status)
//            json.put("age", payload.age)
//            json.put("height", payload.height)
//
//            val bmi =
//                if (payload.height > 0)
//                    payload.weight / (payload.height * payload.height)
//                else
//                    22.0
//            json.put("bmi", bmi)
//
//            jsonArray.put(json)
//
//            FileWriter(file, false).use { writer ->
//                writer.write(jsonArray.toString())
//            }
//            Log.d(TAG, "Saved sample. Total=${jsonArray.length()}")
//
//        } catch (e: Exception) {
//            Log.e(TAG, "Save failed", e)
//        }
//    }
//
//    fun getDatasetSize(context: Context): Int {
//        return try {
//            val file = getDatasetFile(context)
//            if (!file.exists()) return 0
//            val text = file.readText()
//            if (text.isEmpty()) return 0
//            JSONArray(text).length()
//        } catch (e: Exception) {
//            Log.e(TAG, "Size read failed", e)
//            0
//        }
//    }
//
//    fun getAllSamples(context: Context): JSONArray {
//        return try {
//            val file = getDatasetFile(context)
//            if (!file.exists()) return JSONArray()
//            val text = file.readText()
//            if (text.isEmpty()) return JSONArray()
//            JSONArray(text)
//        } catch (e: Exception) {
//            Log.e(TAG, "Get all samples failed", e)
//            JSONArray()
//        }
//    }
//
//    fun getBatch(
//        context: Context,
//        startIndex: Int,
//        batchSize: Int
//    ): JSONArray {
//
//        return try {
//
//            val full = getAllSamples(context)
//            val batch = JSONArray()
//
//            if (full.length() == 0) {
//                return batch
//            }
//
//            val random = java.util.Random()
//
//            val usedIndices = mutableSetOf<Int>()
//
//            for (i in startIndex until (startIndex + batchSize)) {
//                val idx = i % full.length()
//                batch.put(full.getJSONObject(idx))
//            }
//
//            Log.d(
//                TAG,
//                "Random batch fetched size=${batch.length()}"
//            )
//
//            return batch
//
//        } catch (e: Exception) {
//
//            Log.e(TAG, "Batch fetch failed", e)
//            JSONArray()
//        }
//    }
//
//    fun clearDataset(context: Context) {
//        try {
//            val file = getDatasetFile(context)
//            if (file.exists()) file.delete()
//            Log.d(TAG, "Dataset cleared")
//        } catch (e: Exception) {
//            Log.e(TAG, "Clear failed", e)
//        }
//    }
//}

package com.fedflaee.smarthealth.utils

import android.content.Context
import android.util.Log
import com.fedflaee.smarthealth.model.HealthPayload
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileWriter


object LocalDatasetManager {

    private const val TAG = "LocalDatasetManager"
    private const val FILE_NAME = "local_training_dataset.json"

    // Prefs key to track whether the assets dataset has been seeded already
    private const val PREFS_NAME   = "FL_PREFS"
    private const val KEY_SEEDED   = "ASSETS_SEEDED"
    private const val ASSET_FILE   = "client_data_client3.json"

    // ------------------------------------------------------------------
    // Internal helpers
    // ------------------------------------------------------------------

    private fun getDatasetFile(context: Context): File {
        val dir = context.getExternalFilesDir(null)
            ?: throw Exception("External storage not available")
        return File(dir, FILE_NAME)
    }

    // ------------------------------------------------------------------
    // SEED FROM ASSETS  (call once after registration)
    // ------------------------------------------------------------------

    /**
     * Reads client_data_client3.json from assets, converts each record to
     * the internal field schema used by LocalModelTrainer, then appends
     * everything to the on-device dataset file.
     *
     * Safe to call multiple times — it only seeds once (guarded by a
     * SharedPreferences flag). Returns the number of records loaded.
     */
    fun seedFromAssets(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) {
            Log.d(TAG, "Assets already seeded — skipping")
            return 0
        }

        return try {
            val raw = context.assets.open(ASSET_FILE)
                .bufferedReader()
                .use { it.readText() }

            val sourceArray = JSONArray(raw)
            Log.d(TAG, "Loaded ${sourceArray.length()} records from assets")

            val file = getDatasetFile(context)
            val existing: JSONArray = if (file.exists() && file.readText().isNotEmpty())
                JSONArray(file.readText()) else JSONArray()

            for (i in 0 until sourceArray.length()) {
                val src = sourceArray.getJSONObject(i)

                // Map server-side field names → internal field names used
                // by LocalModelTrainer.trainModel()
                val dst = JSONObject().apply {
                    put("heart_rate",        src.optDouble("Heart Rate", 75.0))
                    put("respiratory_rate",  src.optDouble("Respiratory Rate", 15.0))
                    put("temperature",       src.optDouble("Body Temperature", 36.6))
                    put("spo2",              src.optDouble("Oxygen Saturation", 98.0))
                    put("systolic_bp",       src.optDouble("Systolic Blood Pressure", 120.0))
                    put("diastolic_bp",      src.optDouble("Diastolic Blood Pressure", 80.0))
                    put("age",               src.optDouble("Age", 30.0))
                    put("bmi",               src.optDouble("Derived_BMI", 22.0))
                    // Risk Category in the JSON is already 0 / 1
                    put("status",            src.optInt("Risk Category", 0))
                }
                existing.put(dst)
            }

            FileWriter(file, false).use { it.write(existing.toString()) }

            // Mark seeded so we never duplicate
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()

            Log.d(TAG, "Assets seeded. Total samples now: ${existing.length()}")
            sourceArray.length()

        } catch (e: Exception) {
            Log.e(TAG, "seedFromAssets failed", e)
            0
        }
    }

    // ------------------------------------------------------------------
    // SAVE LIVE VITALS (unchanged from original)
    // ------------------------------------------------------------------

    fun saveVitals(
        context: Context,
        payload: HealthPayload
    ) {
        try {
            val file = getDatasetFile(context)

            val jsonArray =
                if (file.exists()) {
                    val text = file.readText()
                    if (text.isEmpty()) JSONArray() else JSONArray(text)
                } else JSONArray()

            val json = JSONObject()
            json.put("timestamp",        payload.timestamp)
            json.put("heart_rate",       payload.heartRate)
            json.put("spo2",             payload.spo2)
            json.put("temperature",      payload.temperature)
            json.put("respiratory_rate", payload.respiratoryRate)
            json.put("systolic_bp",      payload.systolicBP)
            json.put("diastolic_bp",     payload.diastolicBP)
            json.put("status",           payload.status)
            json.put("age",              payload.age)
            json.put("height",           payload.height)

            val bmi = if (payload.height > 0)
                payload.weight / (payload.height * payload.height) else 22.0
            json.put("bmi", bmi)

            jsonArray.put(json)

            FileWriter(file, false).use { it.write(jsonArray.toString()) }
            Log.d(TAG, "Saved sample. Total=${jsonArray.length()}")

        } catch (e: Exception) {
            Log.e(TAG, "Save failed", e)
        }
    }

    // ------------------------------------------------------------------
    // READ HELPERS (unchanged from original)
    // ------------------------------------------------------------------

    fun getDatasetSize(context: Context): Int {
        return try {
            val file = getDatasetFile(context)
            if (!file.exists()) return 0
            val text = file.readText()
            if (text.isEmpty()) return 0
            JSONArray(text).length()
        } catch (e: Exception) {
            Log.e(TAG, "Size read failed", e)
            0
        }
    }

    fun getAllSamples(context: Context): JSONArray {
        return try {
            val file = getDatasetFile(context)
            if (!file.exists()) return JSONArray()
            val text = file.readText()
            if (text.isEmpty()) return JSONArray()
            JSONArray(text)
        } catch (e: Exception) {
            Log.e(TAG, "Get all samples failed", e)
            JSONArray()
        }
    }

    fun getBatch(
        context: Context,
        startIndex: Int,
        batchSize: Int
    ): JSONArray {
        return try {
            val full = getAllSamples(context)
            val batch = JSONArray()

            if (full.length() == 0) return batch

            for (i in startIndex until (startIndex + batchSize)) {
                val idx = i % full.length()
                batch.put(full.getJSONObject(idx))
            }

            Log.d(TAG, "Batch fetched size=${batch.length()}")
            batch

        } catch (e: Exception) {
            Log.e(TAG, "Batch fetch failed", e)
            JSONArray()
        }
    }

    fun clearDataset(context: Context) {
        try {
            val file = getDatasetFile(context)
            if (file.exists()) file.delete()
            // Also reset the seed flag so assets can be reloaded if needed
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(KEY_SEEDED).apply()
            Log.d(TAG, "Dataset cleared")
        } catch (e: Exception) {
            Log.e(TAG, "Clear failed", e)
        }
    }
}