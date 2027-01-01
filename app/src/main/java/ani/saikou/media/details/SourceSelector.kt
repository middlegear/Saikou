package ani.saikou.media.details

import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import ani.saikou.R
import ani.saikou.parsers.BaseSources

internal fun AutoCompleteTextView.bindSourceSelector(
    sources: BaseSources,
    source: Int,
    select: (Int) -> Unit
) {
    val options = sources.list
    setText(sources.nameFor(source), false)
    setAdapter(ArrayAdapter(context, R.layout.item_dropdown, options.map { it.name }))
    setOnItemClickListener { _, _, index, _ -> select(options[index].sourceId) }
}
