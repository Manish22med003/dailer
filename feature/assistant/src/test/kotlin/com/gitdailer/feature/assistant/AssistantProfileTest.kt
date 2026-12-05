package com.gitdailer.feature.assistant

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// org.json is a stub in plain JVM tests; Robolectric provides the real one.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantProfileTest {
    @Test fun nameIsRequiredAndCleaned() {
        assertThat(AssistantProfile(ownerName = "").isValid).isFalse()
        assertThat(AssistantProfile(ownerName = "   ").isValid).isFalse()
        assertThat(AssistantProfile(ownerName = "x".repeat(31)).isValid).isFalse()
        assertThat(AssistantProfile(ownerName = "  Rahul   Sharma ").cleaned().ownerName).isEqualTo("Rahul Sharma")
    }

    @Test fun optionalFieldsAreTrimmedAndCapped() {
        val p = AssistantProfile("Asha", "  Sharma Traders ", "n".repeat(200)).cleaned()
        assertThat(p.businessName).isEqualTo("Sharma Traders")
        assertThat(p.ownerNote).hasLength(AssistantProfile.MAX_NOTE)
    }

    @Test fun jsonUsesTheAgentVariableNames() {
        val j = AssistantProfile("Asha", "", "In meetings until 6 pm", AssistantVoice.MALE).toJson()
        assertThat(j.getString("owner_name")).isEqualTo("Asha")
        assertThat(j.getString("business_name")).isEmpty()
        assertThat(j.getString("owner_note")).isEqualTo("In meetings until 6 pm")
        assertThat(j.getString("voice")).isEqualTo("male")
    }

    @Test fun availabilityAndBackOnGoToTheAgent() {
        val j = AssistantProfile("Asha", availability = Availability.ON_HOLIDAY, backOn = " Monday ", shareableInfo = "Office hours 10-6").toJson()
        assertThat(j.getString("availability")).isEqualTo("on_holiday")
        assertThat(j.getString("back_on")).isEqualTo("Monday")
        assertThat(j.getString("shareable_info")).isEqualTo("Office hours 10-6")
        assertThat(Availability.from("nonsense")).isEqualTo(Availability.UNAVAILABLE)
    }

    @Test fun numberListKeepsOnlyValidNumbers() {
        val list = AssistantJson.numbers("""{"numbers":["+917965862158","bad","+917965862158","+919876543210"]}""")
        assertThat(list).containsExactly("+917965862158", "+919876543210").inOrder()
        assertThat(AssistantJson.numbers(null)).isEmpty()
        assertThat(AssistantJson.numbers("not json")).isEmpty()
    }

    @Test fun setupDialsOnlyTheChosenForwards() {
        val n = "+917965862152"
        assertThat(AssistantCodes.someOn(n, setOf(ForwardType.BUSY, ForwardType.NO_ANSWER)))
            .containsExactly("**61*+917965862152*11*20#", "**67*+917965862152#").inOrder()
        assertThat(AssistantCodes.someOn(n, emptySet())).isEmpty()
    }

    @Test fun numbersAreShownReadably() {
        assertThat(formatNumber("+917965862152")).isEqualTo("+91 79658 62152")
        assertThat(formatNumber("+14155550100")).isEqualTo("+14155550100")
    }

    @Test fun unknownVoiceFallsBackToFemale() {
        assertThat(AssistantVoice.from(null)).isEqualTo(AssistantVoice.FEMALE)
        assertThat(AssistantVoice.from("robot")).isEqualTo(AssistantVoice.FEMALE)
        assertThat(AssistantVoice.from("male")).isEqualTo(AssistantVoice.MALE)
    }

    @Test fun oneTapRunsEveryTypeInOrder() {
        val n = "+917965862152"
        assertThat(AssistantCodes.allOn(n)).containsExactly("**61*+917965862152*11*20#", "**67*+917965862152#", "**62*+917965862152#").inOrder()
        assertThat(AssistantCodes.allOff()).containsExactly("##61#", "##67#", "##62#").inOrder()
        assertThat(AssistantCodes.allOff()).doesNotContain("##002#")
    }
}
