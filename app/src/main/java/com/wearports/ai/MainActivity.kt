package com.wearports.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.wearports.ai.core.JobKind
import com.wearports.ai.core.Provider
import com.wearports.ai.ui.AppTheme
import com.wearports.ai.ui.ProviderTheme
import com.wearports.ai.ui.screens.ChatScreen
import com.wearports.ai.ui.screens.CreateScreen
import com.wearports.ai.ui.screens.FeaturesScreen
import com.wearports.ai.ui.screens.HomeScreen
import com.wearports.ai.ui.screens.JobScreen
import com.wearports.ai.ui.screens.JobsScreen
import com.wearports.ai.ui.screens.KeyEditScreen
import com.wearports.ai.ui.screens.KeysScreen
import com.wearports.ai.ui.screens.LiveScreen
import com.wearports.ai.ui.screens.ModelsScreen
import com.wearports.ai.ui.screens.PairPhoneScreen
import com.wearports.ai.ui.screens.PairQrScreen
import com.wearports.ai.ui.screens.ProviderScreen
import com.wearports.ai.ui.screens.SettingsScreen

class MainActivity : ComponentActivity() {
    private var pendingJob by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        pendingJob = intent.getStringExtra(EXTRA_JOB)
        applyDemoExtra(intent)
        setContent {
            AppTheme {
                val nav = rememberSwipeDismissableNavController()
                LaunchedEffect(pendingJob) {
                    pendingJob?.let { nav.navigate(Routes.job(it)); pendingJob = null }
                }
                AppScaffold {
                    SwipeDismissableNavHost(navController = nav, startDestination = "home") {
                        composable("home") { HomeScreen(nav) }
                        composable("provider/{p}") { ProviderTheme(it.provider()) { ProviderScreen(nav, it.provider()) } }
                        composable(
                            "chat/{p}/{conv}?mode={mode}",
                            arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "" }),
                        ) {
                            val p = it.provider()
                            ProviderTheme(p) { ChatScreen(nav, p, it.arg("conv"), it.arg("mode")) }
                        }
                        composable("live/{p}") { ProviderTheme(it.provider()) { LiveScreen(nav, it.provider()) } }
                        composable("create/{p}/{kind}") {
                            ProviderTheme(it.provider()) { CreateScreen(nav, it.provider(), JobKind.valueOf(it.arg("kind"))) }
                        }
                        composable("jobs") { JobsScreen(nav) }
                        composable("job/{id}") { JobScreen(nav, it.arg("id")) }
                        composable("settings") { SettingsScreen(nav) }
                        composable("keys") { KeysScreen(nav) }
                        composable("key/{p}") { ProviderTheme(it.provider()) { KeyEditScreen(nav, it.provider()) } }
                        composable("pair/phone") { PairPhoneScreen(nav) }
                        composable("pair/qr") { PairQrScreen() }
                        composable("models") { ModelsScreen() }
                        composable("features/{p}") { ProviderTheme(it.provider()) { FeaturesScreen(it.provider()) } }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_JOB)?.let { pendingJob = it }
        applyDemoExtra(intent)
    }

    /** Scripted showcases: `--ez demo true|false` toggles demo mode from adb. */
    private fun applyDemoExtra(i: Intent) {
        if (i.hasExtra(EXTRA_DEMO)) AiApp.instance.setDemo(i.getBooleanExtra(EXTRA_DEMO, false))
    }

    companion object {
        const val EXTRA_JOB = "job"
        const val EXTRA_DEMO = "demo"
    }
}

object Routes {
    fun provider(p: Provider) = "provider/${p.id}"
    fun chat(p: Provider, conv: String = "new", mode: String = "") = "chat/${p.id}/$conv?mode=$mode"
    fun live(p: Provider) = "live/${p.id}"
    fun create(p: Provider, k: JobKind) = "create/${p.id}/${k.name}"
    fun job(id: String) = "job/$id"
    fun key(p: Provider) = "key/${p.id}"
    fun features(p: Provider) = "features/${p.id}"
}

private fun androidx.navigation.NavBackStackEntry.arg(name: String) = arguments?.getString(name).orEmpty()
private fun androidx.navigation.NavBackStackEntry.provider() = Provider.of(arg("p"))
