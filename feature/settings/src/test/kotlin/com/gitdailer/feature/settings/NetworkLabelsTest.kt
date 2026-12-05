package com.gitdailer.feature.settings

import android.telephony.TelephonyManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NetworkLabelsTest {
    @Test fun voiceNetworkTypeShowsHowCallsAreCarried() {
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_LTE)).isEqualTo(NetworkLabels.Calls.VOLTE)
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_NR)).isEqualTo(NetworkLabels.Calls.VONR)
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_IWLAN)).isEqualTo(NetworkLabels.Calls.WIFI)
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_HSPAP)).isEqualTo(NetworkLabels.Calls.CIRCUIT_3G)
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_EDGE)).isEqualTo(NetworkLabels.Calls.CIRCUIT_2G)
        assertThat(NetworkLabels.calls(TelephonyManager.NETWORK_TYPE_UNKNOWN)).isEqualTo(NetworkLabels.Calls.NONE)
    }

    @Test fun nsaFiveGCountsAsFiveG() {
        assertThat(NetworkLabels.data(TelephonyManager.NETWORK_TYPE_LTE, override5g = true)).isEqualTo("5G")
        assertThat(NetworkLabels.data(TelephonyManager.NETWORK_TYPE_LTE, override5g = false)).isEqualTo("4G")
        assertThat(NetworkLabels.data(TelephonyManager.NETWORK_TYPE_UNKNOWN, override5g = false)).isNull()
    }
}
