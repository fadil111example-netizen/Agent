package com.nexus.agent.ui.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexus.agent.studio.Studio
import com.nexus.agent.studio.template.TemplateGenerator
import com.nexus.agent.studio.template.TemplateSpec
import com.nexus.agent.ui.studio.design.PhonePreview
import com.nexus.agent.ui.studio.design.Sd
import com.nexus.agent.ui.studio.design.SegmentedChip
import com.nexus.agent.ui.studio.design.SheetHeader
import com.nexus.agent.ui.studio.design.StudioButton
import com.nexus.agent.ui.studio.design.StudioDivider
import com.nexus.agent.ui.studio.design.StudioDropdown
import com.nexus.agent.ui.studio.design.StudioField
import com.nexus.agent.ui.studio.design.StudioIconButton
import com.nexus.agent.ui.studio.design.Sx
import com.nexus.agent.ui.studio.design.TemplateCard
import java.io.File

private val apiNames = listOf(
    21 to "5.0 Lollipop", 22 to "5.1 Lollipop", 23 to "6.0 Marshmallow", 24 to "7.0 Nougat", 25 to "7.1 Nougat",
    26 to "8.0 Oreo", 27 to "8.1 Oreo", 28 to "9 Pie", 29 to "10", 30 to "11", 31 to "12", 32 to "12L",
    33 to "13", 34 to "14", 35 to "15",
)

private fun apiLabel(api: Int) = "API $api · Android ${apiNames.firstOrNull { it.first == api }?.second ?: "?"}"

private fun suggestPackage(name: String): String {
    val last = name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.dropWhile { it.isDigit() }
    return "com.contoh." + last.ifEmpty { "aplikasi" }
}

/** Wizard layar penuh: grid template berpratinjau, lalu detail proyek dengan validasi langsung. */
@Composable
fun NewProjectScreen(onDismiss: () -> Unit, onCreate: (TemplateSpec, File) -> Unit, working: Boolean) {
    var selectedId by rememberSaveable { mutableStateOf("compose") }
    var step by rememberSaveable { mutableStateOf(1) }
    var category by rememberSaveable { mutableStateOf("Semua") }
    var name by rememberSaveable { mutableStateOf("AplikasiSaya") }
    var pkg by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf("Kotlin") }
    var minSdk by rememberSaveable { mutableStateOf(24) }
    var targetSdk by rememberSaveable { mutableStateOf(34) }
    var groovy by rememberSaveable { mutableStateOf(false) }
    var location by rememberSaveable { mutableStateOf(0) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val c = Sx.colors
        val info = TemplateGenerator.info(selectedId) ?: TemplateGenerator.templates[1]
        val locations = remember { Studio.locations() }
        val parent = locations[location.coerceIn(0, locations.lastIndex)].second
        val effectivePkg = pkg.ifEmpty { suggestPackage(name) }
        val nameError = remember(name, parent, working) { if (working) null else Studio.nameError(name, parent) }
        val pkgError = if (info.android && !Studio.validPackage(effectivePkg)) "Contoh: com.contoh.app (huruf kecil, minimal satu titik)" else null
        val sdkError = if (info.android && targetSdk < minSdk) "targetSdk harus ≥ minSdk" else null
        val valid = nameError == null && pkgError == null && sdkError == null && !working

        BackHandler { if (step == 2) step = 1 else onDismiss() }
        Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().imePadding()) {
            SheetHeader(
                title = "Proyek Baru",
                subtitle = if (step == 1) "1/2 · Pilih template" else "2/2 · ${info.title}",
                onClose = onDismiss,
                leading = {
                    if (step == 2) StudioIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali", { step = 1 })
                },
            )
            if (step == 1) {
                SegmentedChip(
                    TemplateGenerator.categories, category, { category = it },
                    Modifier.padding(horizontal = Sd.m, vertical = Sd.s),
                )
                val shown = TemplateGenerator.templates.filter { category == "Semua" || it.category == category }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = Sd.m, vertical = Sd.xs),
                    horizontalArrangement = Arrangement.spacedBy(Sd.s),
                    verticalArrangement = Arrangement.spacedBy(Sd.s),
                ) {
                    items(shown, key = { it.id }) { t ->
                        TemplateCard(t.title, t.desc, t.id == selectedId, { selectedId = t.id }) {
                            PhonePreview(t.preview, t.title)
                        }
                    }
                }
            } else {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Sd.m),
                    verticalArrangement = Arrangement.spacedBy(Sd.s),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Sd.m), verticalAlignment = Alignment.CenterVertically) {
                        PhonePreview(info.preview, info.title, 64.dp)
                        Column {
                            Text(info.title, color = c.text)
                            Text(info.desc, color = c.dim)
                        }
                    }
                    StudioField(name, { name = it }, "Nama proyek", error = nameError)
                    if (info.android) StudioField(effectivePkg, { pkg = it.trim() }, "Nama paket", error = pkgError)
                    StudioDropdown(
                        "Lokasi", locations[location.coerceIn(0, locations.lastIndex)].first,
                        locations.map { it.first }, { location = it }, Modifier.fillMaxWidth(),
                    )
                    val languages = when {
                        info.javaOnly -> listOf("Java")
                        info.java -> listOf("Kotlin", "Java")
                        info.android || info.id == "kotlin-console" -> listOf("Kotlin")
                        else -> emptyList()
                    }
                    if (languages.isNotEmpty()) {
                        StudioDropdown(
                            "Bahasa", if (language in languages) language else languages.first(),
                            languages, { language = languages[it] }, Modifier.fillMaxWidth(),
                        )
                    }
                    if (info.android) {
                        val apis = apiNames.map { it.first }
                        StudioDropdown("minSdk", apiLabel(minSdk), apis.map(::apiLabel), { minSdk = apis[it] }, Modifier.fillMaxWidth())
                        val targets = apis.filter { it >= 33 }
                        StudioDropdown("targetSdk", apiLabel(targetSdk), targets.map(::apiLabel), { targetSdk = targets[it] }, Modifier.fillMaxWidth())
                        if (sdkError != null) Text(sdkError, color = c.error)
                    }
                    if (info.gradle) {
                        val dsl = listOf("Kotlin DSL (build.gradle.kts)", "Groovy (build.gradle)")
                        StudioDropdown("Build script", dsl[if (groovy) 1 else 0], dsl, { groovy = it == 1 }, Modifier.fillMaxWidth())
                    }
                }
            }
            StudioDivider()
            Row(Modifier.fillMaxWidth().background(c.panel).padding(Sd.m), horizontalArrangement = Arrangement.spacedBy(Sd.s)) {
                StudioButton("Batal", onDismiss)
                Box(Modifier.weight(1f))
                if (step == 2) StudioButton("Sebelumnya", { step = 1 })
                if (step == 1) StudioButton("Berikutnya", { step = 2 }, primary = true)
                else StudioButton(
                    if (working) "Membuat…" else "Buat",
                    {
                        onCreate(
                            TemplateSpec(
                                id = info.id, name = name, pkg = effectivePkg, minSdk = minSdk, targetSdk = targetSdk,
                                useJava = language == "Java", groovy = groovy,
                            ),
                            parent,
                        )
                    },
                    primary = true, enabled = valid,
                )
            }
        }
    }
}
