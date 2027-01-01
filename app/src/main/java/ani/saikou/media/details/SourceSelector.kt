package ani.saikou.media.details

import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import ani.saikou.R
import ani.saikou.parsers.BaseSources

internal fun AutoCompleteTextView.bindSourceSelector(
    sources: BaseSources,
    source: Int,
    allowNone: Boolean = false,
    select: (Int) -> Unit
) {
    val options = buildList {
        if (allowNone) add(BaseSources.NONE to context.getString(R.string.none))
        sources.list.forEach { add(it.sourceId to it.name) }
    }
    setText(sources.nameFor(source), false)
    setAdapter(ArrayAdapter(context, R.layout.item_dropdown, options.map { it.second }))
    setOnItemClickListener { _, _, index, _ -> select(options[index].first) }
}
