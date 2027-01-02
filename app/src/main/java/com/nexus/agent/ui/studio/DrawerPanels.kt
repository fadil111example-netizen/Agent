package com.nexus.agent.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexus.agent.studio.StudioStore
import com.nexus.agent.studio.sync.AndroidNode
import com.nexus.agent.studio.sync.AndroidTree
import com.nexus.agent.studio.sync.ModuleModel
import com.nexus.agent.studio.sync.ProjectModel
import com.nexus.agent.studio.sync.VariantModel
import com.nexus.agent.ui.studio.design.Sd
import com.nexus.agent.ui.studio.design.SegmentedChip
import com.nexus.agent.ui.studio.design.SmallTag
import com.nexus.agent.ui.studio.design.StudioButton
import com.nexus.agent.ui.studio.design.StudioDivider
import com.nexus.agent.ui.studio.design.StudioDropdown
import com.nexus.agent.ui.studio.design.StudioEmptyState
import com.nexus.agent.ui.studio.design.StudioIconButton
import com.nexus.agent.ui.studio.design.Sx
import com.nexus.agent.ui.studio.design.VerticalLine
import com.nexus.agent.ui.studio.design.fileVisual
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class DrawerTool(val title: String, val icon: ImageVector) {
    PROJECT("Project", Icons.Rounded.Folder),
    SEARCH("Search", Icons.Rounded.Search),
    GIT("Git", Icons.Rounded.AccountTree),
    DEPENDENCIES("Dependencies", Icons.Rounded.Extension),
    VARIANTS("Build Variants", Icons.Rounded.Tune),
}

/** Pilihan modul & varian tersimpan per proyek. */
object VariantStore {
    fun module(root: File): String? = StudioStore.state.value.activeModule[root.absolutePath]
    fun variant(root: File, module: String): String? = StudioStore.state.value.variants[root.absolutePath + "|" + module]
    fun setModule(root: File, module: String) =
        StudioStore.update { it.copy(activeModule = it.activeModule + (root.absolutePath to module)) }

    fun setVariant(root: File, module: String, variant: String) =
        StudioStore.update { it.copy(variants = it.variants + ((root.absolutePath + "|" + module) to variant)) }

    fun selected(root: File, model: ProjectModel?): Pair<ModuleModel, VariantModel>? {
        val module = model?.module(module(root)) ?: return null
        val variant = model.variant(module, variant(root, module.path)) ?: return null
        return module to variant
    }
}

/** Isi drawer: rail vertikal + panel alat terpilih. */
@Composable
fun StudioDrawer(
    vm: StudioViewModel,
    tool: DrawerTool,
    onTool: (DrawerTool) -> Unit,
    model: ProjectModel?,
    syncing: Boolean,
    onSync: () -> Unit,
    onOpenFile: (File) -> Unit,
    onAddDependency: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Sx.colors
    Row(modifier.background(c.panel)) {
        Column(
            Modifier.width(Sd.rail).fillMaxHeight().background(c.bg).padding(vertical = Sd.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DrawerTool.entries.forEach { t ->
                StudioIconButton(t.icon, t.title, { onTool(t) }, selected = t == tool, tint = c.dim)
            }
        }
        VerticalLine(Modifier.fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(start = Sd.m, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tool.title.uppercase(), Modifier.weight(1f).padding(vertical = Sd.s), style = MaterialTheme.typography.labelMedium, color = c.dim)
                StudioIconButton(Icons.Rounded.Sync, "Sync proyek", onSync, size = 32.dp, enabled = !syncing, tint = c.dim)
            }
            StudioDivider()
            when (tool) {
                DrawerTool.PROJECT -> ProjectView(vm, model, onOpenFile)
                DrawerTool.SEARCH -> SearchPanel(vm)
                DrawerTool.GIT -> GitPanel(vm)
                DrawerTool.DEPENDENCIES -> DependenciesView(model, syncing, onSync, onAddDependency)
                DrawerTool.VARIANTS -> VariantsView(vm.root, model, syncing, onSync)
            }
        }
    }
}

@Composable
private fun ProjectView(vm: StudioViewModel, model: ProjectModel?, onOpenFile: (File) -> Unit) {
    val android = remember(vm.treeVersion) {
        com.nexus.agent.studio.sync.GradleFiles.isGradleProject(vm.root)
    }
    var mode by rememberSaveable { mutableStateOf("Android") }
    val shown = if (android) mode else "Files"
    Column(Modifier.fillMaxSize()) {
        if (android) SegmentedChip(listOf("Android", "Files"), shown, { mode = it }, Modifier.padding(horizontal = Sd.s, vertical = Sd.xs))
        if (shown == "Files") {
            FileTree(vm, onOpenFile = onOpenFile, modifier = Modifier.weight(1f).fillMaxWidth())
        } else {
            AndroidTreeView(vm, model, onOpenFile) { file ->
                vm.expandTo(file)
                mode = "Files"
            }
        }
    }
}

@Composable
private fun AndroidTreeView(vm: StudioViewModel, model: ProjectModel?, onOpenFile: (File) -> Unit, onReveal: (File) -> Unit) {
    val c = Sx.colors
    var toggled by rememberSaveable { mutableStateOf(listOf<String>()) }
    val nodes by produceState(emptyList<AndroidNode>(), vm.treeVersion, model, toggled) {
        value = withContext(Dispatchers.IO) { runCatching { AndroidTree.build(vm.root, model, toggled.toSet()) }.getOrDefault(emptyList()) }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(nodes, key = { it.key }) { node ->
            val file = node.file
            val active = file != null && file.path == vm.activePath
            Row(
                Modifier.fillMaxWidth().background(if (active) c.accentSoft else c.panel)
                    .combinedClickable(
                        onClick = {
                            if (file != null) onOpenFile(file)
                            else toggled = if (node.key in toggled) toggled - node.key else toggled + node.key
                        },
                        onLongClick = { if (file != null) onReveal(file) },
                        onLongClickLabel = "Tampilkan di mode Files",
                    )
                    .heightIn(min = 32.dp).padding(start = (4 + node.depth * 12).dp, end = Sd.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (node.group) {
                    Icon(
                        if (node.open) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight,
                        null, Modifier.size(16.dp), tint = c.dim,
                    )
                    Icon(
                        if (node.depth == 0) Icons.Rounded.Layers else Icons.Rounded.Folder,
                        null, Modifier.padding(horizontal = 4.dp).size(16.dp), tint = if (node.depth == 0) c.accent else fileVisual("", true).color,
                    )
                } else {
                    val visual = fileVisual(file!!.name)
                    Icon(visual.icon, null, Modifier.padding(start = 16.dp, end = 6.dp).size(16.dp), tint = visual.color)
                }
                Text(node.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (node.hint.isNotEmpty()) {
                    Text("  (${node.hint})", style = MaterialTheme.typography.labelSmall, color = c.dim, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun NeedSync(syncing: Boolean, onSync: () -> Unit) {
    StudioEmptyState(
        Icons.Rounded.Sync,
        if (syncing) "Sedang sync…" else "Belum ada data sync",
        "Data ini diambil dari model Gradle proyek.",
        Modifier.fillMaxWidth(),
    ) { if (!syncing) StudioButton("Sync Now", onSync, primary = true) }
}

@Composable
private fun DependenciesView(model: ProjectModel?, syncing: Boolean, onSync: () -> Unit, onAdd: () -> Unit) {
    val c = Sx.colors
    if (model == null) {
        NeedSync(syncing, onSync)
        return
    }
    var closed by rememberSaveable { mutableStateOf(listOf<String>()) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { StudioButton("Tambah / cek pembaruan", onAdd, Modifier.fillMaxWidth().padding(Sd.s)) }
        model.modules.filter { it.dependencies.isNotEmpty() || it.variants.isNotEmpty() }.forEach { module ->
            val open = module.path !in closed
            item(key = module.path) {
                Row(
                    Modifier.fillMaxWidth().clickable { closed = if (open) closed + module.path else closed - module.path }
                        .heightIn(min = 36.dp).padding(horizontal = Sd.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (open) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowRight, null, tint = c.dim)
                    Text(module.path, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    SmallTag("${module.dependencies.size}")
                }
            }
            if (open) {
                items(module.unresolved) { u ->
                    Text("Gagal diresolusi: $u", Modifier.padding(start = 32.dp, end = Sd.s), style = MaterialTheme.typography.labelMedium, color = c.error)
                }
                module.dependencies.groupBy { it.configuration }.forEach { (configuration, list) ->
                    item { Text(configuration, Modifier.padding(start = 24.dp, top = Sd.xs), style = MaterialTheme.typography.labelSmall, color = c.accent) }
                    items(list) { d ->
                        Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = Sd.s, top = 2.dp, bottom = 2.dp)) {
                            Text(if (d.isProject) d.label else d.name, style = MaterialTheme.typography.bodySmall)
                            if (!d.isProject) {
                                val version = when {
                                    d.resolved.isNotEmpty() && d.version.isNotEmpty() && d.resolved != d.version -> "${d.version} → ${d.resolved}"
                                    d.version.isEmpty() && d.resolved.isNotEmpty() -> "${d.resolved} (dari BOM)"
                                    else -> d.effectiveVersion.ifEmpty { "?" }
                                }
                                Text("${d.group} · $version", style = MaterialTheme.typography.labelSmall, color = c.dim)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantsView(root: File, model: ProjectModel?, syncing: Boolean, onSync: () -> Unit) {
    val c = Sx.colors
    val data by StudioStore.state.collectAsState()
    if (model == null || model.buildable.isEmpty()) {
        NeedSync(syncing, onSync)
        return
    }
    val activeModule = model.module(data.activeModule[root.absolutePath])
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text("Modul bertanda dipakai tombol Run.", Modifier.padding(Sd.s), style = MaterialTheme.typography.labelMedium, color = c.dim) }
        items(model.buildable, key = { it.path }) { module ->
            val selected = model.variant(module, data.variants[root.absolutePath + "|" + module.path])
            Column(Modifier.fillMaxWidth().padding(horizontal = Sd.s, vertical = Sd.xs)) {
                Row(
                    Modifier.fillMaxWidth().clickable { VariantStore.setModule(root, module.path) }.heightIn(min = 36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val on = module.path == activeModule?.path
                    Icon(
                        if (on) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                        if (on) "Modul aktif" else "Jadikan aktif", Modifier.size(18.dp), tint = if (on) c.accent else c.dim,
                    )
                    Text(module.path, Modifier.weight(1f).padding(horizontal = Sd.s), style = MaterialTheme.typography.titleSmall)
                    SmallTag(module.type)
                }
                StudioDropdown(
                    "Build variant", selected?.name ?: "-", module.variants.map { it.name },
                    { VariantStore.setVariant(root, module.path, module.variants[it].name) }, Modifier.fillMaxWidth(),
                )
                Text(
                    "compileSdk ${module.compileSdk} · minSdk ${module.minSdk} · targetSdk ${module.targetSdk}" +
                        (if (module.flavors.isNotEmpty()) " · flavor: ${module.flavors.joinToString()}" else ""),
                    Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = c.dim,
                )
            }
        }
    }
}
