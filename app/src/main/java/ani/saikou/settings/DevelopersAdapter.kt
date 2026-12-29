package ani.saikou.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import ani.saikou.openLinkInBrowser
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun Contributors(people: Array<Developer>) {
    people.forEach { person ->
        Row(Modifier.fillMaxWidth().clickable { openLinkInBrowser(person.url) }
            .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlideImage(model = person.pfp, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(person.name, style = MaterialTheme.typography.titleMedium)
                Text(person.role, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
