package com.applicationrush.elise2027

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.applicationrush.elise2027.ui.screens.MainScreen
import com.applicationrush.elise2027.ui.screens.OnboardingScreen
import com.applicationrush.elise2027.ui.theme.ElizeTheme
import com.applicationrush.elise2027.ui.viewmodel.VoteViewModel
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.review.ReviewManagerFactory

class MainActivity : ComponentActivity() {

    private val updateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { /* mise à jour annulée ou échouée — on laisse l'utilisateur continuer */ }

    private val updateManager by lazy { AppUpdateManagerFactory.create(this) }

    // Vrai quand Play a fini de télécharger la mise à jour : reste à proposer l'installation.
    private var updateReady by mutableStateOf(false)

    private val installListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) updateReady = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        updateManager.registerListener(installListener)
        checkForUpdate()
        setContent {
            ElizeTheme {
                val vm: VoteViewModel = viewModel()
                val onboardingDone by vm.onboardingDone.collectAsState()

                if (updateReady) {
                    AlertDialog(
                        onDismissRequest = { updateReady = false },
                        title = { Text("Mise à jour prête") },
                        text = { Text("La nouvelle version est téléchargée. Redémarrer l'app pour l'installer ?") },
                        confirmButton = {
                            TextButton(onClick = { updateManager.completeUpdate() }) { Text("Redémarrer") }
                        },
                        dismissButton = {
                            TextButton(onClick = { updateReady = false }) { Text("Plus tard") }
                        },
                    )
                }

                LaunchedEffect(Unit) {
                    vm.requestReview.collect { requestInAppReview() }
                }

                AnimatedContent(
                    targetState = onboardingDone,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "screen_transition",
                ) { done ->
                    if (done) {
                        MainScreen(viewModel = vm)
                    } else {
                        OnboardingScreen(onStart = { vm.markOnboardingDone() })
                    }
                }
            }
        }
    }

    // Propose la notation native de l'app (fenêtre système Play), juste après le premier vote.
    private fun requestInAppReview() {
        val manager = ReviewManagerFactory.create(this)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful) {
                manager.launchReviewFlow(this, task.result)
                // Le système décide s'il affiche réellement la fenêtre (quota Play) —
                // aucune garantie ni callback de résultat, par design de l'API.
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Téléchargement terminé pendant que l'app était en arrière-plan : on propose l'installation.
        updateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) updateReady = true
        }
    }

    override fun onDestroy() {
        updateManager.unregisterListener(installListener)
        super.onDestroy()
    }

    // Mise à jour flexible : Play affiche sa fenêtre native, télécharge en arrière-plan,
    // puis `installListener` propose de redémarrer pour installer.
    private fun checkForUpdate() {
        updateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            ) {
                updateManager.startUpdateFlowForResult(
                    info,
                    updateLauncher,
                    AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
                )
            }
        }
    }
}
