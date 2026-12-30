package cu.picta.adminstudio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import cu.picta.adminstudio.ui.screens.DashboardScreen
import cu.picta.adminstudio.ui.screens.LoginScreen
import cu.picta.adminstudio.ui.screens.ModerationScreen
import cu.picta.adminstudio.ui.screens.ModulesExplorerScreen
import cu.picta.adminstudio.ui.screens.PublicationsScreen
import cu.picta.adminstudio.ui.screens.UploadScreen
import cu.picta.adminstudio.ui.theme.PictaAdminTheme
import cu.picta.adminstudio.ui.theme.PictaSurface

class MainActivity : ComponentActivity() {

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val app = PictaStudioApp.from(this)
        setContent {
            PictaAdminTheme {
                PictaStudioRoot(app)
            }
        }
    }
}

private enum class AppTab(val label: String) {
    Dashboard("Inicio"),
    Videos("Videos"),
    Upload("Subir"),
    Moderation("Moderar"),
    Modules("Módulos")
}

@Composable
private fun PictaStudioRoot(app: PictaStudioApp) {
    val user by app.sessionStore.user.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(AppTab.Dashboard) }

    if (user == null || app.sessionStore.getAccessToken() == null) {
        LoginScreen(
            apiClient = app.apiClient,
            storageNotice = app.sessionStore.storageNotice,
            onLoginSuccess = { currentTab = AppTab.Dashboard }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = PictaSurface) {
                NavigationBarItem(
                    selected = currentTab == AppTab.Dashboard,
                    onClick = { currentTab = AppTab.Dashboard },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                    label = { Text(AppTab.Dashboard.label) }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.Videos,
                    onClick = { currentTab = AppTab.Videos },
                    icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                    label = { Text(AppTab.Videos.label) }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.Upload,
                    onClick = { currentTab = AppTab.Upload },
                    icon = { Icon(Icons.Default.CloudUpload, contentDescription = null) },
                    label = { Text(AppTab.Upload.label) }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.Moderation,
                    onClick = { currentTab = AppTab.Moderation },
                    icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                    label = { Text(AppTab.Moderation.label) }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.Modules,
                    onClick = { currentTab = AppTab.Modules },
                    icon = { Icon(Icons.Default.Apps, contentDescription = null) },
                    label = { Text(AppTab.Modules.label) }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (currentTab) {
                AppTab.Dashboard -> DashboardScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onNavigateToUpload = { currentTab = AppTab.Upload },
                    onNavigateToVideos = { currentTab = AppTab.Videos },
                    onNavigateToModeration = { currentTab = AppTab.Moderation },
                    onLogout = { currentTab = AppTab.Dashboard }
                )
                AppTab.Videos -> PublicationsScreen(
                    apiClient = app.apiClient,
                    snackbarHostState = snackbarHostState
                )
                AppTab.Upload -> UploadScreen(
                    apiClient = app.apiClient,
                    snackbarHostState = snackbarHostState
                )
                AppTab.Moderation -> ModerationScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    snackbarHostState = snackbarHostState
                )
                AppTab.Modules -> ModulesExplorerScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore
                )
            }
        }
    }
}
