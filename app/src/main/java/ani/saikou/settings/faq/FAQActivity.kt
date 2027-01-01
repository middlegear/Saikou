package ani.saikou.settings.faq

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.saikou.R
import ani.saikou.download.DownloadsActivity
import ani.saikou.openLinkInBrowser
import ani.saikou.settings.accounts.AccountsActivity
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.settingsPage
import ani.saikou.settings.components.settingsRow
import ani.saikou.torrserver.TorrServerActivity
import ani.saikou.updater.UpdateActivity

class FAQActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.faq_heading, R.drawable.ic_round_help_24) {
            var expanded by rememberSaveable { mutableIntStateOf(0) }
            faqTopics.forEach { section ->
                SettingsGroup(section.title) {
                    section.questions.forEach { question ->
                        AnswerRow(question, expanded == question.title, toggle = {
                            expanded = if (expanded == question.title) 0 else question.title
                        }, follow = ::openHelpLink)
                    }
                }
            }
            SettingsGroup(R.string.help_feedback) {
                Destination(androidx.compose.ui.res.painterResource(R.drawable.ic_github), R.string.help_report) {
                    openLinkInBrowser(getString(R.string.github) + "/issues/new")
                }
                Destination(androidx.compose.ui.res.painterResource(R.drawable.ic_discord), R.string.help_discord) {
                    openLinkInBrowser(getString(R.string.discord))
                }
            }
        }
    }

    private fun openHelpLink(link: HelpLink) {
        when (link) {
            HelpLink.Torrent -> startActivity(Intent(this, TorrServerActivity::class.java))
            HelpLink.Accounts -> startActivity(Intent(this, AccountsActivity::class.java))
            HelpLink.Downloads -> startActivity(Intent(this, DownloadsActivity::class.java))
            HelpLink.Update -> UpdateActivity.launch(this, forceCheck = true)
        }
    }
}

@Composable
private fun AnswerRow(question: Question, open: Boolean,
                      toggle: () -> Unit, follow: (HelpLink) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val angle by animateFloatAsState(if (open) 180f else 0f, label = "Answer arrow")
    Column(Modifier.settingsRow()) {
        Row(Modifier.fillMaxWidth().clickable(
            role = Role.Button, onClick = toggle,
            onClickLabel = stringResource(if (open) R.string.faq_collapse else R.string.faq_expand)
        ).padding(horizontal = 16.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(question.title), Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.bodyLarge, fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium,
                color = colors.onSurface)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(angle),
                tint = colors.onSurface.copy(alpha = 0.7f))
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text(stringResource(question.answer), style = MaterialTheme.typography.bodyLarge,
                    fontSize = 16.sp, lineHeight = 26.sp, color = colors.onSurface)
                question.links.forEach { link ->
                    FilledTonalButton(onClick = { follow(link) }, modifier = Modifier.padding(top = 10.dp)) {
                        Text(stringResource(link.label))
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Rounded.ArrowOutward, null, Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
