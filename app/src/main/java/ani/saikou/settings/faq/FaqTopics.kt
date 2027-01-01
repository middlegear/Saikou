package ani.saikou.settings.faq

import ani.saikou.R

internal enum class HelpLink(val label: Int) {
    Torrent(R.string.faq_torrent),
    Accounts(R.string.faq_accounts),
    Downloads(R.string.faq_downloads),
    Update(R.string.faq_update)
}

internal class Question(val title: Int, val answer: Int, vararg val links: HelpLink)
internal class Topic(val title: Int, val questions: List<Question>)

internal val faqTopics = listOf(
    Topic(R.string.faq_topic_stream, listOf(
        Question(R.string.faq_q_p2p, R.string.faq_a_p2p, HelpLink.Torrent),
        Question(R.string.faq_q_debrid, R.string.faq_a_debrid),
        Question(R.string.faq_q_connect, R.string.faq_a_connect, HelpLink.Accounts),
        Question(R.string.faq_q_providers, R.string.faq_a_providers, HelpLink.Accounts),
        Question(R.string.faq_q_buffer, R.string.faq_a_buffer),
    )),
    Topic(R.string.faq_topic_offline, listOf(
        Question(R.string.faq_q_episodes, R.string.faq_a_episodes, HelpLink.Downloads),
        Question(R.string.faq_q_sleep, R.string.faq_a_sleep),
        Question(R.string.faq_q_failed, R.string.faq_a_failed, HelpLink.Downloads),
    )),
    Topic(R.string.faq_topic_player, listOf(
        Question(R.string.faq_q_skips, R.string.faq_a_skips),
        Question(R.string.faq_q_reader, R.string.faq_a_reader),
        Question(R.string.faq_q_source, R.string.faq_a_source),
        Question(R.string.faq_q_empty, R.string.faq_a_empty),
    )),
    Topic(R.string.faq_topic_tracking, listOf(
        Question(R.string.faq_q_rpc, R.string.faq_a_rpc, HelpLink.Accounts),
        Question(R.string.faq_q_intro, R.string.faq_a_intro, HelpLink.Accounts),
        Question(R.string.faq_q_progress, R.string.faq_a_progress, HelpLink.Accounts),
    )),
    Topic(R.string.faq_topic_updates, listOf(
        Question(R.string.faq_q_release, R.string.faq_a_release, HelpLink.Update),
        Question(R.string.faq_q_notify, R.string.faq_a_notify, HelpLink.Update),
    )),
)
