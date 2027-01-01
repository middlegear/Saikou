package ani.saikou

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Animatable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import ani.saikou.settings.appearance.MaterialPalette
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnticipateInterpolator
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.doOnAttach
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.cardview.widget.CardView
import ani.saikou.media.components.MediaAdaptor
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.anilist.AnilistHomeViewModel
import ani.saikou.databinding.ActivityMainBinding
import ani.saikou.databinding.SplashScreenBinding
import ani.saikou.home.HomeFragment
import ani.saikou.home.browse.AnimeFragment
import ani.saikou.home.browse.MangaFragment
import ani.saikou.home.login.LoginFragment
import ani.saikou.home.offline.NoInternet
import ani.saikou.media.details.MediaDetailsActivity
import ani.saikou.others.CustomBottomDialog
import ani.saikou.settings.UserInterfaceSettings
import ani.saikou.subcriptions.Subscription.Companion.startSubscription
import ani.saikou.updater.AppUpdater
import ani.saikou.updater.UpdateActivity
import ani.saikou.updater.UpdateState
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import java.io.Serializable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.joery.animatedbottombar.AnimatedBottomBar

class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_OPEN_HOME = "ani.saikou.OPEN_HOME"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) setIntent(intent)
    }

    private lateinit var binding: ActivityMainBinding
    internal var splashCoveringCards = false
        private set
    private var cardEntrancePending = true
    private var load = false
    private var uiSettings = UserInterfaceSettings()

    private var lastAppliedStartTab: Int? = null
    private var batteryPromptPending = false
    private var requestingNotifications = false

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        requestingNotifications = false
        if (isGranted) {
            startSubscription(force = true)
        }
        showBatteryPromptIfReady()
    }

    private val initialPalette = MaterialPalette.current

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("active_tab", selectedOption)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch(Dispatchers.IO) {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                ani.saikou.download.Downloads.restore(applicationContext)
            }
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        var doubleBackToExitPressedOnce = false
        onBackPressedDispatcher.addCallback(this) {
            if (doubleBackToExitPressedOnce) {
                finish()
            }
            doubleBackToExitPressedOnce = true
            snackString(this@MainActivity.getString(R.string.back_to_exit))
            Handler(Looper.getMainLooper()).postDelayed(
                { doubleBackToExitPressedOnce = false },
                2000
            )
        }

        binding.root.isMotionEventSplittingEnabled = false

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val splash = SplashScreenBinding.inflate(layoutInflater)
            binding.root.addView(splash.root)
            beginSplashExit()
            (splash.splashImage.drawable as Animatable).start()
            lifecycleScope.launch {
                delay(2000.milliseconds)
                ObjectAnimator.ofFloat(
                    splash.root,
                    View.TRANSLATION_Y,
                    0f,
                    -splash.root.height.toFloat()
                ).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd {
                        binding.root.removeView(splash.root)
                        finishSplashExit()
                    }
                    start()
                }
            }
        } else {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                beginSplashExit()
                ObjectAnimator.ofFloat(
                    splashScreenView,
                    View.TRANSLATION_Y,
                    0f,
                    -splashScreenView.height.toFloat()
                ).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd {
                        splashScreenView.remove()
                        finishSplashExit()
                    }
                    start()
                }
            }
        }

        uiSettings = loadData("ui_settings") ?: uiSettings
        selectedOption = if (intent.getBooleanExtra(EXTRA_OPEN_HOME, false)) 1
            else savedInstanceState?.getInt("active_tab", uiSettings.defaultStartUpTab) ?: uiSettings.defaultStartUpTab
        lastAppliedStartTab = uiSettings.defaultStartUpTab

        binding.root.doOnAttach {
            initActivity(this)
            binding.navbarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight
            }
        }

        if (!isOnline(this)) {
            snackString(this@MainActivity.getString(R.string.no_internet_connection))
            startActivity(Intent(this, NoInternet::class.java))
        } else {
            val model: AnilistHomeViewModel by viewModels()

            val navbar = binding.navbar
            bottomBar = navbar
            navbar.visibility = View.VISIBLE
            binding.mainProgressBar.visibility = View.GONE

            val mainViewPager = binding.viewpager
            mainViewPager.isUserInputEnabled = false
            supportFragmentManager.registerFragmentLifecycleCallbacks(
                object : FragmentManager.FragmentLifecycleCallbacks() {
                    override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                        if (f is AnimeFragment || f is MangaFragment || f is HomeFragment) {
                            scheduleCardEntrances(f)
                        }
                    }
                }, false
            )
            mainViewPager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle)
            mainViewPager.setPageTransformer(ZoomOutPageTransformer(uiSettings))

            navbar.setOnTabSelectListener(object : AnimatedBottomBar.OnTabSelectListener {
                override fun onTabSelected(
                    lastIndex: Int,
                    lastTab: AnimatedBottomBar.Tab?,
                    newIndex: Int,
                    newTab: AnimatedBottomBar.Tab
                ) {
                    navbar.animate().translationZ(12f).setDuration(200).start()
                    showTab(newIndex)
                }
            })

            navigateToTab(selectedOption)

            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    AppUpdater.updateState.collect { state ->
                        if (state is UpdateState.Available && ani.saikou.updater.UpdateWorker.automatic(this@MainActivity)) {
                            if (AppUpdater.shouldLaunchUpdate(state.version)) {
                                UpdateActivity.launch(this@MainActivity)
                            }
                        }
                    }
                }
            }

            if (!load) {
                load = true
                lifecycleScope.launch(Dispatchers.IO) {
                    val intentTask = async {
                        val id = intent.extras?.getInt("mediaId", 0) ?: 0
                        val isMAL = intent.extras?.getBoolean("mal") ?: false
                        val cont = intent.extras?.getBoolean("continue") ?: false
                        if (id != 0) {
                            val media = Anilist.query.getMedia(id, isMAL)
                            if (media != null) {
                                media.cameFromContinue = cont
                                withContext(Dispatchers.Main) {
                                    startActivity(
                                        Intent(this@MainActivity, MediaDetailsActivity::class.java)
                                            .putExtra("media", media as Serializable)
                                    )
                                }
                            } else {
                                withContext(Dispatchers.Main) {
                                    snackString(getString(R.string.anilist_not_found))
                                }
                            }
                        }
                    }

                    try {
                        model.loadMain(this@MainActivity)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }

                    intentTask.await()
                    startSubscription(force = false)
                }
            }

            batteryPromptPending = !getSharedPreferences("setup", MODE_PRIVATE)
                .getBoolean("battery_prompt_shown", false)
            // onResumeFragments can run before the activity lifecycle reaches RESUMED.
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    binding.root.post { showBatteryPromptIfReady() }
                }
            }
            checkNotificationPermission()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!isDialogDisabled(this)) {
                    val manager =
                        getSystemService(android.content.pm.verify.domain.DomainVerificationManager::class.java)
                    val userState = manager.getDomainVerificationUserState(packageName)

                    val isLinkHandlingAllowed = userState?.isLinkHandlingAllowed ?: false
                    val domains = userState?.hostToStateMap?.values
                    val allSelected = domains?.isNotEmpty() == true && domains.all {
                        it == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_SELECTED ||
                                it == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_VERIFIED
                    }

                    if (!isLinkHandlingAllowed || !allSelected) {
                        val offerBatterySettings = batteryPromptPending
                        batteryPromptPending = false
                        CustomBottomDialog.newInstance().apply {
                            title = "Allow Saikou to automatically open Anilist & MAL Links?"
                            val md =
                                "Open settings & click **+Add Links** & select Anilist & Mal urls"

                            addView(TextView(this@MainActivity).apply {
                                Markwon.builder(this@MainActivity)
                                    .usePlugin(SoftBreakAddsNewLinePlugin.create())
                                    .build()
                                    .setMarkdown(this, md)
                            })

                            setNegativeButton(this@MainActivity.getString(R.string.no)) {
                                disableLinkDialog(this@MainActivity)
                                dismiss()
                                batteryPromptPending = offerBatterySettings
                                binding.root.post { showBatteryPromptIfReady() }
                            }

                            setOnDismissListener {
                                batteryPromptPending = offerBatterySettings
                                binding.root.post { showBatteryPromptIfReady() }
                            }
                            setPositiveButton(this@MainActivity.getString(R.string.yes)) {
                                batteryPromptPending = offerBatterySettings
                                tryWith(true) {
                                    startActivity(
                                        Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
                                            .setData(Uri.parse("package:$packageName"))
                                    )
                                }
                                dismiss()
                            }
                        }.show(supportFragmentManager, "dialog")
                    }
                }
            }
        }
    }

    private fun showBatteryPromptIfReady() {
        if (!batteryPromptPending || requestingNotifications || isFinishing ||
            supportFragmentManager.isStateSaved || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) return
        batteryPromptPending = false
        val power = getSystemService(PowerManager::class.java) ?: return
        if (power.isIgnoringBatteryOptimizations(packageName)) return
        if (supportFragmentManager.findFragmentByTag("battery_setup") != null) return

        val prompt = CustomBottomDialog.newInstance().apply {
            title = this@MainActivity.getString(R.string.download_sleep_title)
            addView(TextView(this@MainActivity).apply { setText(R.string.download_sleep_hint) })
            setNegativeButton(this@MainActivity.getString(R.string.no)) { }
            setPositiveButton(this@MainActivity.getString(R.string.download_battery_settings)) {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: android.content.ActivityNotFoundException) {
                    tryWith(true) {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                }
            }
        }
        prompt.showNow(supportFragmentManager, "battery_setup")
        if (prompt.dialog?.isShowing == true) {
            getSharedPreferences("setup", MODE_PRIVATE).edit().putBoolean("battery_prompt_shown", true).apply()
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val isGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

            if (!isGranted) {
                requestingNotifications = true
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (initialPalette != MaterialPalette.current) {
            recreate()
            return
        }
        if (!::binding.isInitialized) return

        if (intent.getBooleanExtra(EXTRA_OPEN_HOME, false) && binding.viewpager.adapter != null) {
            intent.removeExtra(EXTRA_OPEN_HOME)
            navigateToTab(1)
            return
        }

        val freshSettings = loadData<UserInterfaceSettings>("ui_settings") ?: return
        if (freshSettings.layoutAnimations != uiSettings.layoutAnimations ||
            freshSettings.animationSpeed != uiSettings.animationSpeed
        ) {
            binding.viewpager.setPageTransformer(ZoomOutPageTransformer(freshSettings))
        }
        uiSettings = freshSettings

        if (freshSettings.defaultStartUpTab != lastAppliedStartTab) {
            lastAppliedStartTab = freshSettings.defaultStartUpTab
            navigateToTab(freshSettings.defaultStartUpTab)
        }
    }

    fun navigateToTab(index: Int) {
        if (binding.navbar.selectedIndex != index) {
            binding.navbar.selectTabAt(index)
        }
        showTab(index)
    }

    private fun beginSplashExit() {
        // Keep the pager attached and laid out so cache reads and binding can run immediately.
        splashCoveringCards = true
        cardEntrancePending = true
        binding.viewpager.alpha = 0f
    }

    private fun finishSplashExit() {
        if (!splashCoveringCards || isDestroyed) return
        splashCoveringCards = false
        val pager = binding.viewpager
        pager.alpha = 1f
        // The startup tab can already be selected without ever causing a page change.
        supportFragmentManager.fragments.firstOrNull {
            it.isResumed && (it is AnimeFragment || it is MangaFragment || it is HomeFragment)
        }?.let(::scheduleCardEntrances)
    }

    private fun showTab(index: Int) {
        selectedOption = index
        val pager = binding.viewpager
        if (pager.currentItem == index) return
        cardEntrancePending = true
        pager.setCurrentItem(index, false)
    }

    private fun scheduleCardEntrances(fragment: Fragment) {
        if (splashCoveringCards || !cardEntrancePending) return
        val page = fragment.view ?: return
        // A cold tab's fragment may not exist yet when the pager changes its current index.
        page.doOnPreDraw {
            if (splashCoveringCards || !fragment.isResumed || !cardEntrancePending) return@doOnPreDraw
            cardEntrancePending = false
            if (!uiSettings.layoutAnimations ||
                uiSettings.animationSpeed <= 0f || !android.animation.ValueAnimator.areAnimatorsEnabled()
            ) return@doOnPreDraw
            replayCardEntrances(page)
        }
        page.invalidate()
    }

    private fun replayCardEntrances(page: View) {
        val bounds = android.graphics.Rect()
        var order = 0
        fun visit(view: View) {
            if (view.visibility != View.VISIBLE) return
            val parent = view.parent as? RecyclerView
            if (view is CardView || parent?.getChildViewHolder(view)?.bindingAdapter is MediaAdaptor) {
                if (view.getGlobalVisibleRect(bounds)) {
                    setAnimation(view, uiSettings, duration = 260)
                    view.animation?.startOffset = (order.coerceAtMost(8) * 24 * uiSettings.animationSpeed).toLong()
                    order++
                }
                return
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
        }
        visit(page)
    }

    private class ViewPagerAdapter(fragmentManager: FragmentManager, lifecycle: Lifecycle) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = 3

        override fun createFragment(position: Int): Fragment {
            return when (position) {
                0 -> AnimeFragment()
                1 -> if (!Anilist.token.isNullOrEmpty()) HomeFragment() else LoginFragment()
                2 -> MangaFragment()
                else -> LoginFragment()
            }
        }
    }

    fun isDialogDisabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences("saikou_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("disable_link_dialog", false)
    }

    fun disableLinkDialog(context: Context) {
        val prefs = context.getSharedPreferences("saikou_prefs", Context.MODE_PRIVATE)
        prefs.edit { putBoolean("disable_link_dialog", true) }
    }
}
