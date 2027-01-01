package ani.saikou.settings.components

import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.saikou.R
import ani.saikou.databinding.SourceSelectorBinding
import ani.saikou.loadData
import ani.saikou.media.details.bindSourceSelector
import ani.saikou.parsers.BaseSources
import ani.saikou.saveData

@Composable
internal fun DefaultSourceRow(key: String, sources: BaseSources) {
    AndroidView(
        modifier = Modifier.fillMaxWidth().background(settingsCard).padding(16.dp),
        factory = { context ->
            val binding = SourceSelectorBinding.inflate(LayoutInflater.from(context))
            binding.root.hint = context.getString(R.string.default_source)
            val selected = loadData<Int>(key, context, false)
                ?: sources.list.firstOrNull()?.sourceId ?: BaseSources.NONE
            binding.animeSource.bindSourceSelector(sources, selected, allowNone = true) { id ->
                saveData(key, id, context)
            }
            binding.root
        }
    )
}
