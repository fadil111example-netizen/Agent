package com.nexus.agent

import android.Manifest
import android.content.Intent
import android.widget.Toast
import com.nexus.agent.studio.ApkLab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexus.agent.ui.AppViewModel
import com.nexus.agent.ui.NexusRoot

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Android 8-10: izin penyimpanan runtime biasa (Android 11+ memakai "Akses semua file" lewat Pengaturan).
        if (Build.VERSION.SDK_INT < 30 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            storagePermission.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
            )
        }
        if (savedInstanceState == null) openApkFrom(intent)
        setContent {
            val vm: AppViewModel = viewModel()
            NexusRoot(vm)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openApkFrom(intent)
    }

    /** "Buka dengan…" dari file manager: salin APK ke APK Lab lalu tampilkan. */
    private fun openApkFrom(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        // Hanya content://; file:// bisa dipakai aplikasi lain untuk menunjuk berkas privat kita.
        if (uri.scheme != "content") return
        Graph.scope.launch(Dispatchers.IO) {
            ApkLab.importApk(uri)
                .onSuccess { ApkLab.pending.value = it.absolutePath }
                .onFailure { e ->
                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, "Gagal membuka APK: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
        }
    }

    override fun onStop() {
        super.onStop()
        Graph.store.flush()
    }
}
