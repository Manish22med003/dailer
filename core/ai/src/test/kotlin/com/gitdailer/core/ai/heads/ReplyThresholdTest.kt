package com.gitdailer.core.ai.heads

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.ln

/** Round 5 rule 4 (reference-r5/calibrate.py): below the calibrated reply threshold, or with none, the rules name the situation. */
class ReplyThresholdTest {
    private val labels = HeadsGuardrails.STATUS_LABELS
    private fun logits(top: String, p: Double): DoubleArray {
        // softmax(logits) gives p to [top] and the rest spread evenly
        val rest = (1 - p) / (labels.size - 1)
        return DoubleArray(labels.size) { if (labels[it] == top) ln(p) else ln(rest) }
    }

    @Test fun aboveTheThresholdTheModelNamesTheSituation() {
        assertThat(HeadsGuardrails.replyStatus(logits("driving", 0.97), temperature = 1.0, threshold = 0.9)).isEqualTo("driving")
    }

    @Test fun belowTheThresholdTheRulesDecide() {
        assertThat(HeadsGuardrails.replyStatus(logits("driving", 0.85), temperature = 1.0, threshold = 0.9)).isNull()
    }

    @Test fun noThresholdMeansRulesOnly() {
        // round 2 calibration.json: "reply": {"threshold": null, "note": "keep the rules"}
        assertThat(HeadsGuardrails.replyStatus(logits("driving", 0.999), temperature = 1.0, threshold = null)).isNull()
    }

    @Test fun temperatureIsAppliedBeforeTheThreshold() {
        // 0.95 at T=1 is softer at T=2, and falls under 0.9
        assertThat(HeadsGuardrails.replyStatus(logits("gym", 0.95), temperature = 2.0, threshold = 0.9)).isNull()
    }

    @Test fun statusInputIsWordsWithoutPadding() {
        assertThat(HeadsGuardrails.statusInput("  Driving!! back by 5  ")).isEqualTo("driving back by 5")
        assertThat(HeadsGuardrails.STATUS_LABELS).hasSize(17)
    }
}
