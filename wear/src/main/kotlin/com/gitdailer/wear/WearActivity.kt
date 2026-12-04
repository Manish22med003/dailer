package com.gitdailer.wear

import android.os.Bundle
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Favourites and recents synced from the phone; tapping one asks the phone to place the call. */
class WearActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { WearHome() } }
    }
}

@Composable
private fun WearHome() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf(WearSync.People()) }
    LaunchedEffect(Unit) {
        val client = Wearable.getDataClient(context)
        people = runCatching { WearSync.read(client.getDataItems(WearSync.uri()).await()) }.getOrDefault(WearSync.People())
        val listener = DataClient.OnDataChangedListener { events: DataEventBuffer ->
            events.forEach { e ->
                if (e.dataItem.uri.path == WearSync.PATH_PEOPLE) people = WearSync.fromMap(DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
        }
        client.addListener(listener)
        try { kotlinx.coroutines.awaitCancellation() } finally { client.removeListener(listener) }
    }
    val call: (String) -> Unit = { number ->
        scope.launch {
            val ok = runCatching { WearSync.askPhoneToCall(context, number) }.getOrDefault(false)
            Toast.makeText(context, if (ok) R.string.wear_calling else R.string.wear_no_phone, Toast.LENGTH_SHORT).show()
        }
    }
    val listState = rememberScalingLazyListState()
    Scaffold(timeText = { TimeText() }) {
        ScalingLazyColumn(Modifier.fillMaxSize(), state = listState) {
            if (people.favourites.isEmpty() && people.recents.isEmpty()) {
                item {
                    Text(stringResource(R.string.wear_empty), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(16.dp))
                }
            }
            if (people.favourites.isNotEmpty()) {
                item { ListHeader { Text(stringResource(R.string.wear_favourites)) } }
                items(people.favourites) { p ->
                    Chip(
                        onClick = { call(p.number) },
                        label = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.primaryChipColors(),
                    )
                }
            }
            if (people.recents.isNotEmpty()) {
                item { ListHeader { Text(stringResource(R.string.wear_recents)) } }
                items(people.recents) { p ->
                    val kind = stringResource(when (p.type) { WearSync.MISSED -> R.string.wear_missed; WearSync.OUTGOING -> R.string.wear_outgoing; else -> R.string.wear_incoming })
                    Chip(
                        onClick = { call(p.number) },
                        label = { Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (p.type == WearSync.MISSED) Color(0xFFFF6961) else Color.Unspecified) },
                        secondaryLabel = { Text("$kind · " + DateUtils.getRelativeTimeSpanString(p.time), maxLines = 1) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.secondaryChipColors(),
                    )
                }
            }
        }
    }
}
