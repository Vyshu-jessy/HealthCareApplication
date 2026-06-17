package com.fedflaee.smarthealth.utils

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * FLOrchestrator
 *
 * Single entry-point for the full federated-learning pipeline:
 *   1. Seed the local dataset from assets (once)
 *   2. Fetch the current server round
 *   3. Clear stale "already submitted" flag (server may have reset rounds)
 *   4. Ensure a global model exists locally (fetch if missing)
 *   5. Train the local model on the seeded data
 *   6. Save mask to prefs  ← MUST be before encryption
 *   7. Encrypt the masked weights
 *   8. Upload to the FL server via ApiClient.sendModelUpdate()
 */
object FLOrchestrator {

    private const val TAG = "FLOrchestrator"

    // ------------------------------------------------------------------
    // MAIN ENTRY POINT
    // Called right after registerDevice() succeeds.
    // Runs on IO dispatcher — safe to call from lifecycleScope.launch {}
    // ------------------------------------------------------------------

    suspend fun startFLPipeline(context: Context) = withContext(Dispatchers.IO) {

        Log.d(TAG, "=== FL Pipeline starting ===")

        // ── Step 1: Seed dataset from assets if not done yet ──────────
        val seeded = LocalDatasetManager.seedFromAssets(context)
        Log.d(TAG, "Seeded $seeded new records from assets")

        val datasetSize = LocalDatasetManager.getDatasetSize(context)
        Log.d(TAG, "Total local dataset size: $datasetSize")

        if (datasetSize < 128) {
            Log.w(TAG, "Not enough data ($datasetSize samples). Need at least 128. Aborting.")
            return@withContext
        }

        // ── Step 2: Fetch current server round ────────────────────────
        val serverRound = fetchRoundSuspend()
        if (serverRound == null) {
            Log.e(TAG, "Could not fetch server round. Aborting FL pipeline.")
            return@withContext
        }
        Log.d(TAG, "Server round: $serverRound")

        // ── Step 3: Clear stale submitted flag ────────────────────────
        // The server resets rounds to 0 on every restart. Without clearing
        // this flag, the device sees "already submitted round 0" forever
        // and never trains. We clear it on every fresh pipeline invocation
        // (which only happens after a fresh registration).
        clearSubmittedFlag(context)

        // ── Step 4: Ensure global model is available locally ──────────
        if (LocalModelStorage.loadGlobalModel(context) == null) {
            Log.d(TAG, "No local global model — fetching from server...")
            fetchAndSaveGlobalModel(context)
        }

        // ── Step 5: Train ─────────────────────────────────────────────
        Log.d(TAG, "Starting local training for round $serverRound …")

        if (!LocalModelTrainer.shouldTrain(context)) {
            Log.w(TAG, "shouldTrain() returned false — not enough label diversity yet")
            return@withContext
        }

        val result = LocalModelTrainer.trainModel(context)
        if (result == null) {
            Log.e(TAG, "Training returned null — aborting")
            return@withContext
        }

        val (maskedWeights, mask) = result
        Log.d(TAG, "Training done. Weight vector length: ${maskedWeights.size}")

        // ── Step 6: Save mask BEFORE encryption ───────────────────────
        // AESEncryptionManager.encryptPayload() reads the mask from prefs
        // during encryption, so it MUST be persisted before that call.
        saveMaskToPrefs(context, mask)

        // ── Step 7: Encrypt ───────────────────────────────────────────
        val encryptedFile = try {
            AESEncryptionManager.encryptPayload(context, maskedWeights, serverRound)
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed", e)
            return@withContext
        }
        Log.d(TAG, "Encrypted file ready: ${encryptedFile.length()} bytes")

        // ── Step 8: Upload ────────────────────────────────────────────
        Log.d(TAG, "Uploading model update for round $serverRound …")
        ApiClient.sendModelUpdate(context, encryptedFile, serverRound)

        Log.d(TAG, "=== FL Pipeline complete for round $serverRound ===")
    }

    // ------------------------------------------------------------------
    // HELPERS
    // ------------------------------------------------------------------

    /** Suspend wrapper around the callback-based ApiClient.getCurrentRound */
    private suspend fun fetchRoundSuspend(): Int? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            ApiClient.getCurrentRound { round ->
                cont.resume(round) {}
            }
        }

    /**
     * Clears the "already submitted" SharedPreferences flag.
     * Needed because the server resets round numbers on every restart,
     * which makes the stale flag block training indefinitely.
     */
    private fun clearSubmittedFlag(context: Context) {
        context.getSharedPreferences("round_prefs", Context.MODE_PRIVATE)
            .edit()
            .remove("submitted_round")
            .apply()
        Log.d(TAG, "Cleared stale submitted_round flag")
    }

    /**
     * Saves the mask to SharedPreferences BEFORE encryptPayload() is called.
     * AESEncryptionManager reads it from prefs during encryption.
     */
    private fun saveMaskToPrefs(context: Context, mask: FloatArray) {
        val maskString = mask.joinToString(",")
        context.getSharedPreferences("secure_aggregation", Context.MODE_PRIVATE)
            .edit()
            .putString("mask", maskString)
            .apply()
        Log.d(TAG, "Mask saved to prefs (${mask.size} values)")
    }

    /**
     * Blocking fetch of the global model from the server.
     * Uses a CountDownLatch to wait for the async callback on the IO thread.
     */
    private fun fetchAndSaveGlobalModel(context: Context) {
        val latch = java.util.concurrent.CountDownLatch(1)
        ApiClient.getGlobalModel(context) { modelResponse ->
            LocalModelStorage.saveGlobalModel(
                context,
                modelResponse.weights,
                modelResponse.bias,
                modelResponse.round
            )
            Log.d(TAG, "Global model fetched and saved (round ${modelResponse.round})")
            latch.countDown()
        }
        latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
    }
}