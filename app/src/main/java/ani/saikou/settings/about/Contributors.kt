package ani.saikou.settings.about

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

data class Developer(
    val name: String,
    val pfp: String,
    val role: String,
    val url: String
)

internal val developers = arrayOf(
    Developer("vorobyovgabriel","https://avatars.githubusercontent.com/u/99561687?s=120&v=4","Owner","https://github.com/vorobyovgabriel"),
    Developer("brahmkshtriya","https://avatars.githubusercontent.com/u/69040506?s=120&v=4","Former Maintainer","https://github.com/brahmkshatriya"),
    Developer("jeelpatel231","https://avatars.githubusercontent.com/u/33726155?s=120&v=4","Contributor","https://github.com/jeelpatel231"),
    Developer("blatzar","https://avatars.githubusercontent.com/u/46196380?s=120&v=4","Contributor","https://github.com/Blatzar"),
    Developer("bilibox","https://avatars.githubusercontent.com/u/1800580?s=120&v=4","Contributor","https://github.com/Bilibox"),
    Developer("sutslec","https://avatars.githubusercontent.com/u/27722281?s=120&v=4","Contributor","https://github.com/Sutslec"),
    Developer("4jx","https://avatars.githubusercontent.com/u/79868816?s=120&v=4","Contributor","https://github.com/4JX"),
    Developer("scrazzz","https://avatars.githubusercontent.com/u/70033559?s=120&v=4","Contributor","https://github.com/scrazzz"),
    Developer("adolar0042","https://avatars.githubusercontent.com/u/39769465?s=120&v=4","Contributor","https://github.com/adolar0042"),
    Developer("diegopyl1209","https://avatars.githubusercontent.com/u/80992641?s=120&v=4","Contributor","https://github.com/diegopyl1209"),
    Developer("sreekrishna2001","https://avatars.githubusercontent.com/u/67505103?s=120&v=4","Contributor","https://github.com/Sreekrishna2001"),
    Developer("riimuru","https://avatars.githubusercontent.com/u/57333995?s=120&v=4","Contributor","https://github.com/riimuru"),
    Developer("vu nguyen","https://avatars.githubusercontent.com/u/68330291?s=120&v=4","Contributor","https://github.com/hoangvu12"),
    Developer("antonydp","https://avatars.githubusercontent.com/u/38143733?s=120&v=4","Contributor","https://github.com/antonydp"),
    Developer("tobybridle","https://avatars.githubusercontent.com/u/52335751?s=120&v=4","Contributor","https://github.com/TobyBridle"),
    Developer("enimax","https://avatars.githubusercontent.com/u/107899019?s=120&v=4","Contributor","https://github.com/enimax-anime"),
    Developer("vipulog","https://avatars.githubusercontent.com/u/90324465?s=120&v=4","Contributor","https://github.com/VipulOG")
)

internal val forks = arrayOf(
    Developer("Saikou TV","https://avatars.githubusercontent.com/u/32782575?s=120&v=4","Nanoc6","https://github.com/Nanoc6/SaikouTV"),
    Developer("Saikou SP (Spanish)","https://avatars.githubusercontent.com/u/80992641?s=120&v=4",".DiegoPYL","https://github.com/Diegopyl1209/saikouSP"),
    Developer("Saikou IT (Italiano)","https://avatars.githubusercontent.com/u/38143733?s=120&v=4","AntonyDP","https://github.com/antonydp/saikou-italiano"),
    Developer("Saikou IN (Indonesian)","https://avatars.githubusercontent.com/u/69040506?s=120&v=4","Brahmkshatriya","https://github.com/saikou-app/saikou-in"),
    Developer("Saikou VN (Vietnamese)","https://avatars.githubusercontent.com/u/68330291?s=120&v=4","Vu Nguyen","https://github.com/hoangvu12/saikou")
)
