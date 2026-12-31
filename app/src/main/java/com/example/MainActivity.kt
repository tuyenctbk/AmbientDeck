package com.example

import com.example.review.InAppReviewAndShareManager

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import com.example.update.InAppUpdateController
import com.example.update.InAppUpdateHost

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.ui.AmbientDeckScreen
import com.example.ui.AmbientDeckViewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.VoidBlack

class MainActivity : ComponentActivity() {
    private lateinit var inAppReviewAndShareManager: InAppReviewAndShareManager

    private lateinit var inAppUpdateController: InAppUpdateController

    private val inAppUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        inAppUpdateController.handleActivityResult(result.resultCode)
    }


    private val viewModel: AmbientDeckViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        inAppReviewAndShareManager = InAppReviewAndShareManager(this).also {
            it.recordAppLaunch()
        }
        inAppUpdateController = InAppUpdateController(this).also {
            it.attach(inAppUpdateLauncher)
        }
        inAppUpdateController.checkForUpdates(manual = false, autoLaunchFlow = true)
        // Keep ambient screen on continuously for Smart TV & Kiosk displays
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        enableEdgeToEdge()

        // Restore persisted user settings before rendering
        viewModel.initSettings(this.applicationContext)
        // Initialize smart engagement manager (updates, rate, share)
        viewModel.initEngagement(this.applicationContext)
        // Initialize voice commands manager
        viewModel.initVoice(this.applicationContext)

        setContent {
            InAppUpdateHost(controller = inAppUpdateController) {

            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = VoidBlack
                ) {
                    AmbientDeckScreen(viewModel = viewModel)
                }
            }
        
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        viewModel.onUserActivity()
        return when (keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                val state = viewModel.uiState.value
                when {
                    state.isScreensaverActive -> {
                        viewModel.onToggleScreensaver(false)
                        true
                    }
                    state.isVoiceOverlayOpen -> {
                        viewModel.onToggleVoiceOverlay(false)
                        true
                    }
                    state.showPrivacyPolicy -> {
                        viewModel.onTogglePrivacyPolicy(false)
                        true
                    }
                    state.pendingPrompt != null -> {
                        viewModel.dismissPrompt()
                        true
                    }
                    state.isArtGalleryOpen -> {
                        viewModel.onToggleArtGallery(false)
                        true
                    }
                    state.inspectedWidget != null -> {
                        viewModel.onInspectWidget(null)
                        true
                    }
                    state.isSettingsOpen -> {
                        viewModel.onToggleSettings(false)
                        true
                    }
                    else -> super.onKeyDown(keyCode, event)
                }
            }
            KeyEvent.KEYCODE_MENU -> {
                viewModel.onToggleSettings(true)
                true
            }
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST -> {
                viewModel.onToggleVoiceOverlay(true)
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_PAGE_DOWN -> {
                viewModel.cycleWallpaper()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_PAGE_UP -> {
                viewModel.nextHistoryItem()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStart()
    }

    override fun onResume() {
        super.onResume()
        if (::inAppUpdateController.isInitialized) inAppUpdateController.resumeStalledUpdateIfNeeded()
    }

    override fun onStop() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (::inAppUpdateController.isInitialized) inAppUpdateController.onDestroy()
        super.onDestroy()
    }
}
