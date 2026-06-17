package com.fedflaee.smarthealth.utils

import android.content.Context
import android.util.Log
import kotlin.math.exp
import kotlin.random.Random

/**
 * LocalModelTrainer
 *
 * Architecture: INPUT(8) → H1(64) → H2(32) → OUTPUT(1)
 * Matches the Python server: hidden_layer_sizes=(64, 32)
 *
 * Weight vector layout (total = 2689):
 *   w1 : 8×64  = 512
 *   w2 : 64×32 = 2048
 *   w3 : 32×1  = 32
 *   b1 : 64
 *   b2 : 32
 *   b3 : 1
 *   ─────────────────
 *   total          = 2689
 */
object LocalModelTrainer {

    private const val TAG = "LocalModelTrainer"

    private const val INPUT_SIZE  = 8
    private const val H1          = 64
    private const val H2          = 32
    private const val OUTPUT_SIZE = 1

    // Total params — must equal what LocalModelStorage.expectedSize computes
    private val TOTAL_WEIGHTS =
        INPUT_SIZE * H1 +   // 512
                H1 * H2 +           // 2048
                H2 * OUTPUT_SIZE +  // 32
                H1 +                // 64
                H2 +                // 32
                OUTPUT_SIZE         // 1   → 2689

    private const val LEARNING_RATE = 0.005f
    private const val EPOCHS        = 8
    private const val BATCH_SIZE    = 128

    // Feature normalisation constants (computed from the full dataset)
    private val FEATURE_MEAN = floatArrayOf(
        79.5337f,   // Heart Rate
        15.4894f,   // Respiratory Rate
        36.7483f,   // Body Temperature
        97.5043f,   // Oxygen Saturation
        124.4379f,  // Systolic BP
        79.4996f,   // Diastolic BP
        53.4462f,   // Age
        25.0036f    // BMI
    )
    private val FEATURE_STD = floatArrayOf(
        11.5528f,
        2.2944f,
        0.4332f,
        1.4425f,
        8.6569f,
        5.7572f,
        20.7867f,
        6.4471f
    )

    // ------------------------------------------------------------------
    // ForwardCache — no h3 field
    // ------------------------------------------------------------------
    data class ForwardCache(
        val h1: FloatArray,
        val h2: FloatArray,
        val output: Float
    )

    // ------------------------------------------------------------------
    // shouldTrain
    // ------------------------------------------------------------------
    fun shouldTrain(context: Context): Boolean {

        val globalModel = LocalModelStorage.loadGlobalModel(context)
        if (globalModel == null) {
            Log.d(TAG, "Global model not ready yet")
            return false
        }

        val totalSamples = LocalDatasetManager.getDatasetSize(context)
        var lastIndex    = RoundManager.getLastTrainedIndex(context)

        if (lastIndex >= totalSamples) {
            Log.d(TAG, "Dataset end reached. Wrapping index.")
            RoundManager.setLastTrainedIndex(context, 0)
            lastIndex = 0
        }

        Log.d(TAG, "TotalSamples=$totalSamples  LastIndex=$lastIndex")

        if (totalSamples < BATCH_SIZE) {
            Log.d(TAG, "Not enough data yet.")
            return false
        }

        val batch  = LocalDatasetManager.getBatch(context, lastIndex, BATCH_SIZE)
        val labels = mutableSetOf<Int>()
        for (i in 0 until batch.length()) {
            labels.add(batch.getJSONObject(i).getInt("status"))
        }

        return labels.size >= 2
    }

    // ------------------------------------------------------------------
    // trainModel
    // ------------------------------------------------------------------
    fun trainModel(context: Context): Pair<FloatArray, FloatArray>? {

        Log.d(TAG, "Local training started")

        return try {
            val startIndex     = RoundManager.getLastTrainedIndex(context)
            val datasetSize    = LocalDatasetManager.getDatasetSize(context)
            val actualBatch    = minOf(BATCH_SIZE, datasetSize)
            val batch          = LocalDatasetManager.getBatch(context, startIndex, actualBatch)

            if (batch.length() == 0) return null

            // ── Parse & normalise samples ──────────────────────────────
            val dataset = mutableListOf<Pair<FloatArray, Int>>()

            for (i in 0 until batch.length()) {
                val json = batch.getJSONObject(i)

                val raw = floatArrayOf(
                    json.optDouble("heart_rate",       0.0).toFloat(),
                    json.optDouble("respiratory_rate", 0.0).toFloat(),
                    json.optDouble("temperature",      0.0).toFloat(),
                    json.optDouble("spo2",             0.0).toFloat(),
                    json.optDouble("systolic_bp",      0.0).toFloat(),
                    json.optDouble("diastolic_bp",     0.0).toFloat(),
                    json.optDouble("age",             30.0).toFloat(),
                    json.optDouble("bmi",             22.0).toFloat()
                )

                val features = FloatArray(INPUT_SIZE) { j ->
                    (raw[j] - FEATURE_MEAN[j]) / FEATURE_STD[j]
                }

                val label = if (json.getInt("status") == 0) 0 else 1
                dataset.add(Pair(features, label))
            }

            val shuffled = dataset.shuffled()

            // ── Load or initialise weights ─────────────────────────────
            val globalModel = LocalModelStorage.loadGlobalModel(context)
            val weights     = globalModel?.first?.copyOf() ?: initializeWeights()

            // ── Train ──────────────────────────────────────────────────
            repeat(EPOCHS) {
                for ((features, label) in shuffled) {
                    val cache = forward(weights, features)
                    backward(weights, features, label, cache)
                }
            }

            // ── Clip weights ───────────────────────────────────────────
            val maxUpdate = 5.0f
            val combined  = weights.copyOf()
            val attacked  = applyAttack(combined, AttackSimulator.AttackType.NONE)

            for (i in attacked.indices) {
                attacked[i] = attacked[i].coerceIn(-maxUpdate, maxUpdate)
            }

            // ── Mask ───────────────────────────────────────────────────
            val std    = 0.00001f
            val rng    = java.util.Random()
            val mask   = FloatArray(attacked.size) { rng.nextGaussian().toFloat() * std }
            val masked = FloatArray(attacked.size) { i -> attacked[i] + mask[i] }

            Log.d(TAG, "Training done. start=$startIndex  w[0]=${weights[0]}")

            val nextIndex = (startIndex + actualBatch).let {
                if (it >= datasetSize) 0 else it
            }
            RoundManager.setLastTrainedIndex(context, nextIndex)

            Pair(masked, mask)

        } catch (e: Exception) {
            Log.e(TAG, "Training failed", e)
            null
        }
    }

    // ------------------------------------------------------------------
    // Weight initialisation
    // ------------------------------------------------------------------
    private fun initializeWeights(): FloatArray =
        FloatArray(TOTAL_WEIGHTS) { Random.nextFloat() * 0.01f }

    // ------------------------------------------------------------------
    // Attack injection (for experiments)
    // ------------------------------------------------------------------
    fun applyAttack(weights: FloatArray, type: AttackSimulator.AttackType): FloatArray {
        when (type) {
            AttackSimulator.AttackType.LARGE_INJECTION ->
                weights.indices.forEach { weights[it] *= 1_000_000f }
            AttackSimulator.AttackType.RANDOM_NOISE ->
                weights.indices.forEach { weights[it] = (-1000..1000).random().toFloat() }
            AttackSimulator.AttackType.SIGN_FLIP ->
                weights.indices.forEach { weights[it] *= -1f }
            AttackSimulator.AttackType.BACKDOOR ->
                weights.indices.forEach { weights[it] += 5000f }
            else -> {}
        }
        return weights
    }

    // ------------------------------------------------------------------
    // Forward pass:  INPUT → H1(ReLU) → H2(ReLU) → OUTPUT(sigmoid)
    // ------------------------------------------------------------------
    private fun forward(weights: FloatArray, input: FloatArray): ForwardCache {

        var idx = 0

        // Unpack weight slices
        val w1 = weights.copyOfRange(idx, idx + INPUT_SIZE * H1);  idx += INPUT_SIZE * H1
        val w2 = weights.copyOfRange(idx, idx + H1 * H2);           idx += H1 * H2
        val w3 = weights.copyOfRange(idx, idx + H2 * OUTPUT_SIZE);  idx += H2 * OUTPUT_SIZE
        val b1 = weights.copyOfRange(idx, idx + H1);                idx += H1
        val b2 = weights.copyOfRange(idx, idx + H2);                idx += H2
        val b3 = weights.copyOfRange(idx, idx + OUTPUT_SIZE)

        // H1
        val h1 = FloatArray(H1) { i ->
            var sum = b1[i]
            for (j in 0 until INPUT_SIZE) sum += input[j] * w1[i * INPUT_SIZE + j]
            maxOf(0f, sum)   // ReLU
        }

        // H2
        val h2 = FloatArray(H2) { i ->
            var sum = b2[i]
            for (j in 0 until H1) sum += h1[j] * w2[i * H1 + j]
            maxOf(0f, sum)   // ReLU
        }

        // Output
        var out = b3[0]
        for (i in 0 until H2) out += h2[i] * w3[i]

        return ForwardCache(h1, h2, sigmoid(out))
    }

    // ------------------------------------------------------------------
    // Backward pass (SGD)
    // ------------------------------------------------------------------
    private fun backward(
        weights: FloatArray,
        input:   FloatArray,
        label:   Int,
        cache:   ForwardCache
    ) {
        val target  = label.toFloat()
        val output  = cache.output
        val dOutput = (output - target) * output * (1f - output)  // BCE + sigmoid grad

        // Segment start indices (must mirror forward() unpacking order)
        var idx       = 0
        val w1Start   = idx;  idx += INPUT_SIZE * H1
        val w2Start   = idx;  idx += H1 * H2
        val w3Start   = idx;  idx += H2 * OUTPUT_SIZE
        val b1Start   = idx;  idx += H1
        val b2Start   = idx;  idx += H2
        val b3Start   = idx

        // ── Output → H2 ───────────────────────────────────────────────
        val dH2 = FloatArray(H2)
        for (i in 0 until H2) {
            val grad = dOutput * cache.h2[i]
            dH2[i]  = dOutput * weights[w3Start + i]   // propagate before update
            weights[w3Start + i] -= LEARNING_RATE * grad
        }
        weights[b3Start] -= LEARNING_RATE * dOutput

        // ── H2 → H1 ───────────────────────────────────────────────────
        val dH1 = FloatArray(H1)
        for (i in 0 until H2) {
            val reluGrad = if (cache.h2[i] > 0f) 1f else 0f
            val gradBase = dH2[i] * reluGrad
            for (j in 0 until H1) {
                val wIdx = w2Start + i * H1 + j
                dH1[j] += gradBase * weights[wIdx]      // propagate before update
                weights[wIdx] -= LEARNING_RATE * gradBase * cache.h1[j]
            }
            weights[b2Start + i] -= LEARNING_RATE * gradBase
        }

        // ── H1 → Input ────────────────────────────────────────────────
        for (i in 0 until H1) {
            val reluGrad = if (cache.h1[i] > 0f) 1f else 0f
            val gradBase = dH1[i] * reluGrad
            for (j in 0 until INPUT_SIZE) {
                weights[w1Start + i * INPUT_SIZE + j] -= LEARNING_RATE * gradBase * input[j]
            }
            weights[b1Start + i] -= LEARNING_RATE * gradBase
        }
    }

    // ------------------------------------------------------------------
    private fun sigmoid(x: Float) = 1f / (1f + exp(-x))
}