package com.nexus.agent.studio

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexus.agent.Graph
import com.nexus.agent.MainActivity
import com.nexus.agent.R
import java.io.File

object BuildNotifier {
    fun show(project: String, r: BuildResult) {
        val ctx = Graph.app
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("studio_build", "Build Studio", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val text = if (r.success) "Sukses dalam ${r.seconds} dtk" else "Gagal · ${r.problems.count { !it.warning }} error"
            nm.notify(
                4100,
                NotificationCompat.Builder(ctx, "studio_build")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Build $project")
                    .setContentText(text)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}

object AppLauncher {
    fun packageOf(apk: File): String? = runCatching {
        Graph.app.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)?.packageName
    }.getOrNull()

    /** Buka aplikasi yang sudah dipasang; mengembalikan pesan bila tidak bisa. */
    fun open(apk: File): String? {
        val ctx = Graph.app
        val pkg = packageOf(apk) ?: return "Nama paket APK tidak terbaca"
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "$pkg belum terpasang (atau tidak punya layar utama). Pasang dulu."
        return runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }.getOrElse { "Tidak bisa membuka: ${it.message}" }
    }
}
