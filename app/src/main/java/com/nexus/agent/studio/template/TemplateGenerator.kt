package com.nexus.agent.studio.template

/** Gambar mini yang dipakai pratinjau template. */
enum class PreviewKind { NONE, EMPTY, VIEWS, BOTTOM_NAV, DRAWER, TABS, SETTINGS, LOGIN, LIST_DETAIL, MVVM, ROOM, NETWORK, MODULES, LIBRARY, NATIVE, CONSOLE, WEB }

data class TemplateInfo(
    val id: String,
    val title: String,
    val desc: String,
    val category: String,
    val android: Boolean,
    val preview: PreviewKind,
    /** true bila template juga tersedia dalam Java. */
    val java: Boolean = false,
    /** true bila hanya tersedia dalam Java (konsol Java). */
    val javaOnly: Boolean = false,
    val gradle: Boolean = true,
)

data class TemplateSpec(
    val id: String,
    val name: String,
    val pkg: String,
    val minSdk: Int = 24,
    val targetSdk: Int = 34,
    val useJava: Boolean = false,
    val groovy: Boolean = false,
)

/** Generator proyek. Murni Kotlin (tanpa API Android) supaya bisa diuji unit. */
object TemplateGenerator {
    const val GRADLE = "8.9"
    const val AGP = "8.5.2"
    const val KOTLIN = "2.0.20"
    const val NDK = "28.2.13676358"

    val categories = listOf("Semua", "Android", "Native", "Konsol", "Web")

    val templates = listOf(
        TemplateInfo("no-activity", "No Activity", "Manifest & resource saja", "Android", true, PreviewKind.NONE, java = true),
        TemplateInfo("compose", "Empty Compose", "Jetpack Compose + Material 3", "Android", true, PreviewKind.EMPTY),
        TemplateInfo("views", "Empty Views", "Layout XML + AppCompat", "Android", true, PreviewKind.VIEWS, java = true),
        TemplateInfo("bottom-nav", "Bottom Navigation", "Tiga tujuan di bawah", "Android", true, PreviewKind.BOTTOM_NAV),
        TemplateInfo("drawer", "Navigation Drawer", "Menu samping", "Android", true, PreviewKind.DRAWER),
        TemplateInfo("tabs", "Tabs", "Tab di bawah app bar", "Android", true, PreviewKind.TABS),
        TemplateInfo("settings", "Settings", "Sakelar tersimpan", "Android", true, PreviewKind.SETTINGS),
        TemplateInfo("login", "Login", "Form dengan validasi", "Android", true, PreviewKind.LOGIN),
        TemplateInfo("list-detail", "List / Detail", "Daftar dan halaman rinci", "Android", true, PreviewKind.LIST_DETAIL),
        TemplateInfo("mvvm-compose", "MVVM", "ViewModel + StateFlow", "Android", true, PreviewKind.MVVM),
        TemplateInfo("room", "Room", "Basis data lokal (KSP)", "Android", true, PreviewKind.ROOM),
        TemplateInfo("retrofit", "Retrofit", "REST API", "Android", true, PreviewKind.NETWORK),
        TemplateInfo("multi-module", "Multi-module", "Modul app + core", "Android", true, PreviewKind.MODULES),
        TemplateInfo("library", "Library", "AAR + unit test", "Android", true, PreviewKind.LIBRARY, java = true),
        TemplateInfo("ndk-cpp", "NDK C++", "JNI + CMake (butuh NDK)", "Native", true, PreviewKind.NATIVE, java = true),
        TemplateInfo("cpp", "C++", "Konsol g++", "Native", false, PreviewKind.CONSOLE, gradle = false),
        TemplateInfo("kotlin-console", "Kotlin", "Konsol (Gradle)", "Konsol", false, PreviewKind.CONSOLE),
        TemplateInfo("java-console", "Java", "Konsol satu berkas", "Konsol", false, PreviewKind.CONSOLE, java = true, javaOnly = true, gradle = false),
        TemplateInfo("python", "Python", "main.py", "Konsol", false, PreviewKind.CONSOLE, gradle = false),
        TemplateInfo("node", "Node.js", "index.js", "Konsol", false, PreviewKind.CONSOLE, gradle = false),
        TemplateInfo("web", "Web", "HTML · CSS · JS", "Web", false, PreviewKind.WEB, gradle = false),
    )

    fun info(id: String): TemplateInfo? = templates.firstOrNull { it.id == id }

    /** Hasil: path relatif → isi berkas. */
    fun generate(spec: TemplateSpec): Map<String, String> {
        val info = requireNotNull(info(spec.id)) { "Template tidak dikenal: ${spec.id}" }
        val java = info.javaOnly || (info.java && spec.useJava)
        val out = LinkedHashMap<String, String>()
        when (spec.id) {
            "cpp" -> out["main.cpp"] = "#include <iostream>\n#include <string>\n\nint main() {\n    std::cout << \"Nama Anda? \";\n    std::string nama;\n    std::getline(std::cin, nama);\n    std::cout << \"Halo, \" << (nama.empty() ? \"dunia\" : nama) << \"!\" << std::endl;\n    return 0;\n}\n"
            "java-console" -> out["Main.java"] = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Halo dari ${spec.name}\");\n    }\n}\n"
            "python" -> out["main.py"] = "def main():\n    print(\"Halo dari ${spec.name}\")\n\n\nif __name__ == \"__main__\":\n    main()\n"
            "node" -> out["index.js"] = "console.log(\"Halo dari ${spec.name}\");\n"
            "web" -> web(spec, out)
            "kotlin-console" -> kotlinConsole(spec, out)
            else -> android(spec, java, out)
        }
        if (info.gradle) {
            out["gradle/wrapper/gradle-wrapper.properties"] =
                "distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\ndistributionUrl=https\\://services.gradle.org/distributions/gradle-$GRADLE-bin.zip\nzipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n"
        }
        out[".gitignore"] = "build/\n.gradle/\nlocal.properties\n.nexus-out/\n.nexus-trash/\n"
        return out
    }

    private fun String.code() = trimIndent().replace('§', '$') + "\n"

    private fun ext(spec: TemplateSpec) = if (spec.groovy) "gradle" else "gradle.kts"

    private fun web(spec: TemplateSpec, out: MutableMap<String, String>) {
        out["index.html"] = """
            <!doctype html>
            <html lang="id">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>${spec.name}</title>
              <link rel="stylesheet" href="style.css">
            </head>
            <body>
              <h1>${spec.name}</h1>
              <button id="tombol">Diketuk 0 kali</button>
              <script src="app.js"></script>
            </body>
            </html>
        """.code()
        out["style.css"] = "body { font-family: sans-serif; margin: 2rem; }\nbutton { padding: .6rem 1rem; font-size: 1rem; }\n"
        out["app.js"] = "let n = 0;\nconst tombol = document.getElementById('tombol');\ntombol.addEventListener('click', () => {\n  n += 1;\n  tombol.textContent = 'Diketuk ' + n + ' kali';\n});\n"
    }

    private fun settings(spec: TemplateSpec, modules: List<String>) = """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositories {
                google()
                mavenCentral()
            }
        }
        rootProject.name = "${spec.name}"
        ${modules.joinToString("\n        ") { "include(\":$it\")" }}
    """.code()

    private fun kotlinConsole(spec: TemplateSpec, out: MutableMap<String, String>) {
        out["settings.${ext(spec)}"] = settings(spec, emptyList())
        out["build.${ext(spec)}"] = """
            plugins {
                id("org.jetbrains.kotlin.jvm") version "$KOTLIN"
                id("application")
            }

            application {
                mainClass.set("MainKt")
            }
        """.code()
        out["gradle.properties"] = "kotlin.code.style=official\n"
        out["src/main/kotlin/Main.kt"] = "fun main() {\n    println(\"Halo dari ${spec.name}\")\n}\n"
    }

    // ------------------------------------------------------------------ Android

    private val composeIds = setOf("compose", "bottom-nav", "drawer", "tabs", "settings", "login", "list-detail", "mvvm-compose", "room", "retrofit", "multi-module")

    private fun android(spec: TemplateSpec, java: Boolean, out: MutableMap<String, String>) {
        val id = spec.id
        val compose = id in composeIds
        val module = if (id == "library") "library" else "app"
        val modules = if (id == "multi-module") listOf("app", "core") else listOf(module)
        val kotlin = !java

        out["settings.${ext(spec)}"] = settings(spec, modules)
        val plugins = buildList {
            add("id(\"com.android.application\") version \"$AGP\" apply false")
            if (id == "library" || id == "multi-module") add("id(\"com.android.library\") version \"$AGP\" apply false")
            if (kotlin) add("id(\"org.jetbrains.kotlin.android\") version \"$KOTLIN\" apply false")
            if (compose) add("id(\"org.jetbrains.kotlin.plugin.compose\") version \"$KOTLIN\" apply false")
            if (id == "room") add("id(\"com.google.devtools.ksp\") version \"$KOTLIN-1.0.25\" apply false")
        }
        out["build.${ext(spec)}"] = "plugins {\n" + plugins.joinToString("") { "    $it\n" } + "}\n"
        out["gradle.properties"] = "android.useAndroidX=true\nkotlin.code.style=official\nandroid.nonTransitiveRClass=true\nandroid.suppressUnsupportedCompileSdk=35\norg.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8\n"

        out["$module/build.${ext(spec)}"] = moduleBuild(spec, kotlin, compose)
        val src = "$module/src/main/java/${spec.pkg.replace('.', '/')}"

        if (id != "library") {
            out["$module/src/main/AndroidManifest.xml"] = manifest(spec, activity = id != "no-activity", compose = compose)
            out["$module/src/main/res/values/strings.xml"] =
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n    <string name=\"app_name\">${spec.name}</string>\n</resources>\n"
        } else {
            out["$module/src/main/AndroidManifest.xml"] = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest />\n"
        }

        when (id) {
            "no-activity" -> Unit
            "views" -> views(spec, java, src, out)
            "library" -> library(spec, java, src, out)
            "ndk-cpp" -> ndk(spec, java, src, out)
            "compose" -> out["$src/MainActivity.kt"] = composeMain(spec, EMPTY_IMPORTS, EMPTY_BODY)
            "bottom-nav" -> out["$src/MainActivity.kt"] = composeMain(spec, BOTTOM_IMPORTS, BOTTOM_BODY)
            "drawer" -> out["$src/MainActivity.kt"] = composeMain(spec, DRAWER_IMPORTS, DRAWER_BODY)
            "tabs" -> out["$src/MainActivity.kt"] = composeMain(spec, TABS_IMPORTS, TABS_BODY)
            "settings" -> out["$src/MainActivity.kt"] = composeMain(spec, SETTINGS_IMPORTS, SETTINGS_BODY)
            "login" -> out["$src/MainActivity.kt"] = composeMain(spec, LOGIN_IMPORTS, LOGIN_BODY)
            "list-detail" -> out["$src/MainActivity.kt"] = composeMain(spec, LIST_IMPORTS, LIST_BODY)
            "mvvm-compose" -> mvvm(spec, src, out)
            "room" -> room(spec, src, out)
            "retrofit" -> retrofit(spec, src, out)
            "multi-module" -> multiModule(spec, src, out)
        }
    }

    private fun moduleBuild(spec: TemplateSpec, kotlin: Boolean, compose: Boolean): String {
        val id = spec.id
        val lib = id == "library"
        val sb = StringBuilder()
        sb.appendLine("plugins {")
        sb.appendLine("    id(\"com.android.${if (lib) "library" else "application"}\")")
        if (kotlin) sb.appendLine("    id(\"org.jetbrains.kotlin.android\")")
        if (compose) sb.appendLine("    id(\"org.jetbrains.kotlin.plugin.compose\")")
        if (id == "room") sb.appendLine("    id(\"com.google.devtools.ksp\")")
        sb.appendLine("}").appendLine()
        sb.appendLine("android {")
        sb.appendLine("    namespace = \"${spec.pkg}\"")
        sb.appendLine("    compileSdk = ${maxOf(34, spec.targetSdk)}").appendLine()
        sb.appendLine("    defaultConfig {")
        if (!lib) sb.appendLine("        applicationId = \"${spec.pkg}\"")
        sb.appendLine("        minSdk = ${spec.minSdk}")
        if (!lib) {
            sb.appendLine("        targetSdk = ${spec.targetSdk}")
            sb.appendLine("        versionCode = 1")
            sb.appendLine("        versionName = \"1.0\"")
        }
        if (id == "ndk-cpp") sb.appendLine("        ndk { abiFilters += \"arm64-v8a\" }")
        sb.appendLine("    }")
        if (!lib) {
            sb.appendLine("    buildTypes {")
            sb.appendLine("        release {")
            sb.appendLine("            // Ganti dengan keystore sendiri sebelum dipublikasikan.")
            sb.appendLine("            signingConfig = signingConfigs.getByName(\"debug\")")
            sb.appendLine("        }")
            sb.appendLine("    }")
        }
        sb.appendLine("    compileOptions {")
        sb.appendLine("        sourceCompatibility = JavaVersion.VERSION_17")
        sb.appendLine("        targetCompatibility = JavaVersion.VERSION_17")
        sb.appendLine("    }")
        if (kotlin) sb.appendLine("    kotlinOptions { jvmTarget = \"17\" }")
        if (compose) sb.appendLine("    buildFeatures { compose = true }")
        if (id == "ndk-cpp") {
            sb.appendLine("    ndkVersion = \"$NDK\"")
            sb.appendLine("    externalNativeBuild { cmake { path = file(\"src/main/cpp/CMakeLists.txt\") } }")
        }
        sb.appendLine("}").appendLine()

        val deps = buildList {
            if (compose) {
                add("implementation(platform(\"androidx.compose:compose-bom:2024.09.03\"))")
                add("implementation(\"androidx.activity:activity-compose:1.9.2\")")
                add("implementation(\"androidx.compose.ui:ui\")")
                add("implementation(\"androidx.compose.material3:material3\")")
                add("implementation(\"androidx.compose.material:material-icons-core\")")
            } else if (id == "views" || id == "ndk-cpp") {
                add("implementation(\"androidx.appcompat:appcompat:1.7.0\")")
                add("implementation(\"com.google.android.material:material:1.12.0\")")
            }
            if (id in setOf("mvvm-compose", "retrofit")) add("implementation(\"androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6\")")
            if (id in setOf("mvvm-compose", "retrofit", "room")) add("implementation(\"androidx.lifecycle:lifecycle-runtime-compose:2.8.6\")")
            if (id == "room") {
                add("implementation(\"androidx.room:room-runtime:2.6.1\")")
                add("implementation(\"androidx.room:room-ktx:2.6.1\")")
                add("ksp(\"androidx.room:room-compiler:2.6.1\")")
            }
            if (id == "retrofit") {
                add("implementation(\"com.squareup.retrofit2:retrofit:2.11.0\")")
                add("implementation(\"com.squareup.retrofit2:converter-gson:2.11.0\")")
            }
            if (id == "multi-module") add("implementation(project(\":core\"))")
            if (lib) add("testImplementation(\"junit:junit:4.13.2\")")
        }
        sb.appendLine("dependencies {")
        deps.forEach { sb.appendLine("    $it") }
        sb.appendLine("}")
        return sb.toString()
    }

    private fun manifest(spec: TemplateSpec, activity: Boolean, compose: Boolean): String {
        val theme = when {
            compose || !activity -> "@android:style/Theme.Material.Light.NoActionBar"
            else -> "@style/Theme.Material3.DayNight.NoActionBar"
        }
        val net = if (spec.id == "retrofit") "    <uses-permission android:name=\"android.permission.INTERNET\" />\n\n" else ""
        val body = if (!activity) "" else """
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
"""
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n" +
            net +
            "    <application\n        android:allowBackup=\"true\"\n        android:label=\"@string/app_name\"\n        android:supportsRtl=\"true\"\n" +
            "        android:theme=\"$theme\">" + body + "    </application>\n</manifest>\n"
    }

    private fun layout(id: String, text: String) = """
        <?xml version="1.0" encoding="utf-8"?>
        <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
            android:layout_width="match_parent"
            android:layout_height="match_parent"
            android:gravity="center"
            android:orientation="vertical"
            android:padding="24dp">

            <TextView
                android:id="@+id/$id"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:text="$text"
                android:textSize="20sp" />
        </LinearLayout>
    """.code()

    private fun views(spec: TemplateSpec, java: Boolean, src: String, out: MutableMap<String, String>) {
        out["app/src/main/res/layout/activity_main.xml"] = layout("title", "@string/app_name")
        if (java) out["$src/MainActivity.java"] = """
            package ${spec.pkg};

            import android.os.Bundle;

            import androidx.appcompat.app.AppCompatActivity;

            public class MainActivity extends AppCompatActivity {
                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);
                    setContentView(R.layout.activity_main);
                }
            }
        """.code()
        else out["$src/MainActivity.kt"] = """
            package ${spec.pkg}

            import android.os.Bundle
            import androidx.appcompat.app.AppCompatActivity

            class MainActivity : AppCompatActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContentView(R.layout.activity_main)
                }
            }
        """.code()
    }

    private fun library(spec: TemplateSpec, java: Boolean, src: String, out: MutableMap<String, String>) {
        val test = "library/src/test/java/${spec.pkg.replace('.', '/')}"
        if (java) {
            out["$src/TextUtil.java"] = """
                package ${spec.pkg};

                public final class TextUtil {
                    private TextUtil() {}

                    public static String capitalize(String text) {
                        if (text.isEmpty()) return text;
                        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
                    }
                }
            """.code()
            out["$test/TextUtilTest.java"] = """
                package ${spec.pkg};

                import static org.junit.Assert.assertEquals;

                import org.junit.Test;

                public class TextUtilTest {
                    @Test
                    public void capitalize() {
                        assertEquals("Halo", TextUtil.capitalize("halo"));
                    }
                }
            """.code()
        } else {
            out["$src/TextUtil.kt"] = """
                package ${spec.pkg}

                object TextUtil {
                    fun capitalize(text: String): String = text.replaceFirstChar { it.uppercase() }
                }
            """.code()
            out["$test/TextUtilTest.kt"] = """
                package ${spec.pkg}

                import org.junit.Assert.assertEquals
                import org.junit.Test

                class TextUtilTest {
                    @Test
                    fun capitalize() {
                        assertEquals("Halo", TextUtil.capitalize("halo"))
                    }
                }
            """.code()
        }
    }

    private fun ndk(spec: TemplateSpec, java: Boolean, src: String, out: MutableMap<String, String>) {
        val jni = spec.pkg.split('.').joinToString("_") { it.replace("_", "_1") }
        out["app/src/main/res/layout/activity_main.xml"] = layout("message", "…")
        out["app/src/main/cpp/CMakeLists.txt"] = """
            cmake_minimum_required(VERSION 3.22.1)
            project(native-lib)

            add_library(native-lib SHARED native-lib.cpp)
            find_library(log-lib log)
            target_link_libraries(native-lib §{log-lib})
        """.code()
        out["app/src/main/cpp/native-lib.cpp"] = """
            #include <jni.h>
            #include <string>

            extern "C" JNIEXPORT jstring JNICALL
            Java_${jni}_MainActivity_stringFromJNI(JNIEnv *env, jobject /* this */) {
                std::string hello = "Halo dari C++";
                return env->NewStringUTF(hello.c_str());
            }
        """.code()
        if (java) out["$src/MainActivity.java"] = """
            package ${spec.pkg};

            import android.os.Bundle;
            import android.widget.TextView;

            import androidx.appcompat.app.AppCompatActivity;

            public class MainActivity extends AppCompatActivity {
                static {
                    System.loadLibrary("native-lib");
                }

                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);
                    setContentView(R.layout.activity_main);
                    TextView message = findViewById(R.id.message);
                    message.setText(stringFromJNI());
                }

                private native String stringFromJNI();
            }
        """.code()
        else out["$src/MainActivity.kt"] = """
            package ${spec.pkg}

            import android.os.Bundle
            import android.widget.TextView
            import androidx.appcompat.app.AppCompatActivity

            class MainActivity : AppCompatActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContentView(R.layout.activity_main)
                    findViewById<TextView>(R.id.message).text = stringFromJNI()
                }

                private external fun stringFromJNI(): String

                companion object {
                    init {
                        System.loadLibrary("native-lib")
                    }
                }
            }
        """.code()
    }

    private fun composeMain(spec: TemplateSpec, imports: String, body: String): String {
        val base = listOf(
            "android.os.Bundle",
            "androidx.activity.ComponentActivity",
            "androidx.activity.compose.setContent",
            "androidx.compose.material3.MaterialTheme",
            "androidx.compose.material3.Text",
            "androidx.compose.runtime.Composable",
        )
        val all = (base + imports.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }).distinct().sorted()
        val head = """
            package ${spec.pkg}

            __IMPORTS__

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContent { MaterialTheme { App() } }
                }
            }
        """.trimIndent().replace("__IMPORTS__", all.joinToString("\n") { "import $it" })
        return head + "\n\n" + body.trimIndent().replace('§', '$').replace("__NAME__", spec.name) + "\n"
    }

    private fun mvvm(spec: TemplateSpec, src: String, out: MutableMap<String, String>) {
        out["$src/MainActivity.kt"] = """
            package ${spec.pkg}

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.compose.material3.MaterialTheme
            import ${spec.pkg}.ui.CounterScreen

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContent { MaterialTheme { CounterScreen() } }
                }
            }
        """.code()
        out["$src/ui/CounterScreen.kt"] = """
            package ${spec.pkg}.ui

            import androidx.compose.foundation.layout.Arrangement
            import androidx.compose.foundation.layout.Column
            import androidx.compose.foundation.layout.fillMaxSize
            import androidx.compose.material3.Button
            import androidx.compose.material3.Text
            import androidx.compose.material3.TextButton
            import androidx.compose.runtime.Composable
            import androidx.compose.runtime.getValue
            import androidx.compose.ui.Alignment
            import androidx.compose.ui.Modifier
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            import androidx.lifecycle.viewmodel.compose.viewModel

            @Composable
            fun CounterScreen(vm: CounterViewModel = viewModel()) {
                val state by vm.state.collectAsStateWithLifecycle()
                Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("Hitungan: §{state.count}")
                    Button(onClick = vm::add) { Text("Tambah") }
                    TextButton(onClick = vm::reset) { Text("Atur ulang") }
                }
            }
        """.code()
        out["$src/ui/CounterViewModel.kt"] = """
            package ${spec.pkg}.ui

            import androidx.lifecycle.ViewModel
            import ${spec.pkg}.data.CounterRepository
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.StateFlow

            data class CounterState(val count: Int = 0)

            class CounterViewModel : ViewModel() {
                private val repository = CounterRepository()
                private val _state = MutableStateFlow(CounterState())
                val state: StateFlow<CounterState> = _state

                fun add() {
                    _state.value = CounterState(repository.increment())
                }

                fun reset() {
                    _state.value = CounterState(repository.reset())
                }
            }
        """.code()
        out["$src/data/CounterRepository.kt"] = """
            package ${spec.pkg}.data

            class CounterRepository {
                private var value = 0
                fun increment(): Int = ++value
                fun reset(): Int {
                    value = 0
                    return value
                }
            }
        """.code()
    }

    private fun room(spec: TemplateSpec, src: String, out: MutableMap<String, String>) {
        out["$src/MainActivity.kt"] = """
            package ${spec.pkg}

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.compose.foundation.layout.Column
            import androidx.compose.foundation.layout.fillMaxSize
            import androidx.compose.foundation.layout.fillMaxWidth
            import androidx.compose.foundation.layout.padding
            import androidx.compose.foundation.layout.safeDrawingPadding
            import androidx.compose.foundation.lazy.LazyColumn
            import androidx.compose.foundation.lazy.items
            import androidx.compose.material3.Button
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.OutlinedTextField
            import androidx.compose.material3.Text
            import androidx.compose.runtime.Composable
            import androidx.compose.runtime.getValue
            import androidx.compose.runtime.mutableStateOf
            import androidx.compose.runtime.remember
            import androidx.compose.runtime.rememberCoroutineScope
            import androidx.compose.runtime.setValue
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.unit.dp
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            import kotlinx.coroutines.launch

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val dao = AppDatabase.get(this).notes()
                    setContent { MaterialTheme { NotesScreen(dao) } }
                }
            }

            @Composable
            private fun NotesScreen(dao: NoteDao) {
                val notes by dao.all().collectAsStateWithLifecycle(emptyList())
                val scope = rememberCoroutineScope()
                var text by remember { mutableStateOf("") }
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                    OutlinedTextField(text, { text = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                    Button(enabled = text.isNotBlank(), onClick = {
                        val note = Note(text = text)
                        text = ""
                        scope.launch { dao.insert(note) }
                    }) { Text("Simpan") }
                    LazyColumn { items(notes, key = { it.id }) { Text(it.text, Modifier.padding(vertical = 8.dp)) } }
                }
            }
        """.code()
        out["$src/Database.kt"] = """
            package ${spec.pkg}

            import android.content.Context
            import androidx.room.Dao
            import androidx.room.Database
            import androidx.room.Entity
            import androidx.room.Insert
            import androidx.room.PrimaryKey
            import androidx.room.Query
            import androidx.room.Room
            import androidx.room.RoomDatabase
            import kotlinx.coroutines.flow.Flow

            @Entity
            data class Note(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String)

            @Dao
            interface NoteDao {
                @Query("SELECT * FROM Note ORDER BY id DESC")
                fun all(): Flow<List<Note>>

                @Insert
                suspend fun insert(note: Note)
            }

            @Database(entities = [Note::class], version = 1, exportSchema = false)
            abstract class AppDatabase : RoomDatabase() {
                abstract fun notes(): NoteDao

                companion object {
                    @Volatile private var instance: AppDatabase? = null

                    fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
                        instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "app.db").build().also { instance = it }
                    }
                }
            }
        """.code()
    }

    private fun retrofit(spec: TemplateSpec, src: String, out: MutableMap<String, String>) {
        out["$src/MainActivity.kt"] = """
            package ${spec.pkg}

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.compose.foundation.layout.fillMaxSize
            import androidx.compose.foundation.layout.padding
            import androidx.compose.foundation.layout.safeDrawingPadding
            import androidx.compose.foundation.lazy.LazyColumn
            import androidx.compose.foundation.lazy.items
            import androidx.compose.material3.Button
            import androidx.compose.material3.CircularProgressIndicator
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.Text
            import androidx.compose.runtime.Composable
            import androidx.compose.runtime.getValue
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.unit.dp
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            import androidx.lifecycle.viewmodel.compose.viewModel

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    setContent { MaterialTheme { PostsScreen() } }
                }
            }

            @Composable
            private fun PostsScreen(vm: PostsViewModel = viewModel()) {
                val state by vm.state.collectAsStateWithLifecycle()
                LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                    if (state.loading) item { CircularProgressIndicator() }
                    state.error?.let { message ->
                        item {
                            Text("Gagal: §message")
                            Button(onClick = vm::load) { Text("Coba lagi") }
                        }
                    }
                    items(state.posts, key = { it.id }) { Text(it.title, Modifier.padding(vertical = 8.dp)) }
                }
            }
        """.code()
        out["$src/PostsViewModel.kt"] = """
            package ${spec.pkg}

            import androidx.lifecycle.ViewModel
            import androidx.lifecycle.viewModelScope
            import kotlinx.coroutines.CancellationException
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.StateFlow
            import kotlinx.coroutines.launch

            data class PostsState(val loading: Boolean = true, val posts: List<Post> = emptyList(), val error: String? = null)

            class PostsViewModel : ViewModel() {
                private val _state = MutableStateFlow(PostsState())
                val state: StateFlow<PostsState> = _state

                init {
                    load()
                }

                fun load() {
                    _state.value = PostsState()
                    viewModelScope.launch {
                        _state.value = try {
                            PostsState(loading = false, posts = Api.instance.posts())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            PostsState(loading = false, error = e.message ?: "tidak diketahui")
                        }
                    }
                }
            }
        """.code()
        out["$src/Api.kt"] = """
            package ${spec.pkg}

            import retrofit2.Retrofit
            import retrofit2.converter.gson.GsonConverterFactory
            import retrofit2.http.GET

            data class Post(val id: Int, val title: String)

            interface Api {
                @GET("posts")
                suspend fun posts(): List<Post>

                companion object {
                    val instance: Api by lazy {
                        Retrofit.Builder()
                            .baseUrl("https://jsonplaceholder.typicode.com/")
                            .addConverterFactory(GsonConverterFactory.create())
                            .build()
                            .create(Api::class.java)
                    }
                }
            }
        """.code()
    }

    private fun multiModule(spec: TemplateSpec, src: String, out: MutableMap<String, String>) {
        out["core/build.${ext(spec)}"] = """
            plugins {
                id("com.android.library")
                id("org.jetbrains.kotlin.android")
            }

            android {
                namespace = "${spec.pkg}.core"
                compileSdk = ${maxOf(34, spec.targetSdk)}

                defaultConfig {
                    minSdk = ${spec.minSdk}
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions { jvmTarget = "17" }
            }
        """.code()
        out["core/src/main/java/${spec.pkg.replace('.', '/')}/core/Greeter.kt"] = """
            package ${spec.pkg}.core

            object Greeter {
                fun greet(name: String): String = "Halo, §name!"
            }
        """.code()
        out["$src/MainActivity.kt"] = composeMain(
            spec,
            EMPTY_IMPORTS + "\n${spec.pkg}.core.Greeter",
            EMPTY_BODY.replace("Text(\"__NAME__\"", "Text(Greeter.greet(\"__NAME__\")"),
        )
    }

    // ------------------------------------------------------------------ isi Compose

    private const val EMPTY_IMPORTS = """
        androidx.compose.foundation.layout.Arrangement
        androidx.compose.foundation.layout.Column
        androidx.compose.foundation.layout.Spacer
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.height
        androidx.compose.material3.Button
        androidx.compose.material3.Surface
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableIntStateOf
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Alignment
        androidx.compose.ui.Modifier
        androidx.compose.ui.unit.dp
    """

    private const val EMPTY_BODY = """
        @Composable
        private fun App() {
            var count by rememberSaveable { mutableIntStateOf(0) }
            Surface(Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("__NAME__", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { count++ }) { Text("Diketuk §count kali") }
                }
            }
        }
    """

    private const val BOTTOM_IMPORTS = """
        androidx.compose.foundation.layout.Box
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.padding
        androidx.compose.material.icons.Icons
        androidx.compose.material.icons.filled.Favorite
        androidx.compose.material.icons.filled.Home
        androidx.compose.material.icons.filled.Person
        androidx.compose.material3.Icon
        androidx.compose.material3.NavigationBar
        androidx.compose.material3.NavigationBarItem
        androidx.compose.material3.Scaffold
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableIntStateOf
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Alignment
        androidx.compose.ui.Modifier
    """

    private const val BOTTOM_BODY = """
        @Composable
        private fun App() {
            var selected by rememberSaveable { mutableIntStateOf(0) }
            val titles = listOf("Beranda", "Favorit", "Profil")
            val icons = listOf(Icons.Filled.Home, Icons.Filled.Favorite, Icons.Filled.Person)
            Scaffold(
                bottomBar = {
                    NavigationBar {
                        titles.forEachIndexed { index, title ->
                            NavigationBarItem(
                                selected = selected == index,
                                onClick = { selected = index },
                                icon = { Icon(icons[index], contentDescription = null) },
                                label = { Text(title) },
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(titles[selected], style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    """

    private const val DRAWER_IMPORTS = """
        androidx.compose.foundation.layout.Box
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.padding
        androidx.compose.material.icons.Icons
        androidx.compose.material.icons.filled.Menu
        androidx.compose.material3.DrawerValue
        androidx.compose.material3.ExperimentalMaterial3Api
        androidx.compose.material3.Icon
        androidx.compose.material3.IconButton
        androidx.compose.material3.ModalDrawerSheet
        androidx.compose.material3.ModalNavigationDrawer
        androidx.compose.material3.NavigationDrawerItem
        androidx.compose.material3.Scaffold
        androidx.compose.material3.TopAppBar
        androidx.compose.material3.rememberDrawerState
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableIntStateOf
        androidx.compose.runtime.rememberCoroutineScope
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Alignment
        androidx.compose.ui.Modifier
        androidx.compose.ui.unit.dp
        kotlinx.coroutines.launch
    """

    private const val DRAWER_BODY = """
        @OptIn(ExperimentalMaterial3Api::class)
        @Composable
        private fun App() {
            val drawer = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            var selected by rememberSaveable { mutableIntStateOf(0) }
            val pages = listOf("Beranda", "Galeri", "Tentang")
            ModalNavigationDrawer(
                drawerState = drawer,
                drawerContent = {
                    ModalDrawerSheet {
                        Text("__NAME__", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
                        pages.forEachIndexed { index, page ->
                            NavigationDrawerItem(
                                label = { Text(page) },
                                selected = selected == index,
                                onClick = {
                                    selected = index
                                    scope.launch { drawer.close() }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                },
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(pages[selected]) },
                            navigationIcon = {
                                IconButton(onClick = { scope.launch { drawer.open() } }) {
                                    Icon(Icons.Filled.Menu, contentDescription = "Menu")
                                }
                            },
                        )
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                        Text(pages[selected])
                    }
                }
            }
        }
    """

    private const val TABS_IMPORTS = """
        androidx.compose.foundation.layout.Box
        androidx.compose.foundation.layout.Column
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.safeDrawingPadding
        androidx.compose.material3.Tab
        androidx.compose.material3.TabRow
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableIntStateOf
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Alignment
        androidx.compose.ui.Modifier
    """

    private const val TABS_BODY = """
        @Composable
        private fun App() {
            var selected by rememberSaveable { mutableIntStateOf(0) }
            val tabs = listOf("Satu", "Dua", "Tiga")
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                TabRow(selectedTabIndex = selected) {
                    tabs.forEachIndexed { index, title ->
                        Tab(selected = selected == index, onClick = { selected = index }, text = { Text(title) })
                    }
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Halaman §{tabs[selected]}", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    """

    private const val SETTINGS_IMPORTS = """
        android.content.Context
        androidx.compose.foundation.layout.Column
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.padding
        androidx.compose.foundation.layout.safeDrawingPadding
        androidx.compose.material3.ListItem
        androidx.compose.material3.Switch
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableStateOf
        androidx.compose.runtime.remember
        androidx.compose.runtime.setValue
        androidx.compose.ui.Modifier
        androidx.compose.ui.platform.LocalContext
        androidx.compose.ui.unit.dp
    """

    private const val SETTINGS_BODY = """
        @Composable
        private fun App() {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Text("Pengaturan", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineSmall)
                Option("notifications", "Notifikasi", "Terima pemberitahuan")
                Option("sync", "Sinkronisasi", "Perbarui data otomatis")
                Option("data_saver", "Hemat data", "Kurangi pemakaian internet")
            }
        }

        @Composable
        private fun Option(key: String, title: String, summary: String) {
            val context = LocalContext.current
            val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
            var checked by remember { mutableStateOf(prefs.getBoolean(key, false)) }
            ListItem(
                headlineContent = { Text(title) },
                supportingContent = { Text(summary) },
                trailingContent = {
                    Switch(checked = checked, onCheckedChange = {
                        checked = it
                        prefs.edit().putBoolean(key, it).apply()
                    })
                },
            )
        }
    """

    private const val LOGIN_IMPORTS = """
        androidx.compose.foundation.layout.Arrangement
        androidx.compose.foundation.layout.Column
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.fillMaxWidth
        androidx.compose.foundation.layout.padding
        androidx.compose.foundation.layout.safeDrawingPadding
        androidx.compose.material3.Button
        androidx.compose.material3.OutlinedTextField
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableStateOf
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Alignment
        androidx.compose.ui.Modifier
        androidx.compose.ui.text.input.PasswordVisualTransformation
        androidx.compose.ui.unit.dp
    """

    private const val LOGIN_BODY = """
        @Composable
        private fun App() {
            var email by rememberSaveable { mutableStateOf("") }
            var password by rememberSaveable { mutableStateOf("") }
            var signedIn by rememberSaveable { mutableStateOf(false) }
            val emailValid = '@' in email && '.' in email.substringAfter('@')
            val passwordValid = password.length >= 8
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                if (signedIn) {
                    Text("Masuk sebagai §email", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { signedIn = false; password = "" }) { Text("Keluar") }
                } else {
                    Text("Masuk", style = MaterialTheme.typography.headlineMedium)
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        isError = email.isNotEmpty() && !emailValid,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Kata sandi (min. 8)") },
                        isError = password.isNotEmpty() && !passwordValid,
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Ganti dengan pemanggilan server autentikasi Anda.
                    Button(
                        onClick = { signedIn = true },
                        enabled = emailValid && passwordValid,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Masuk") }
                }
            }
        }
    """

    private const val LIST_IMPORTS = """
        androidx.activity.compose.BackHandler
        androidx.compose.foundation.clickable
        androidx.compose.foundation.layout.Column
        androidx.compose.foundation.layout.fillMaxSize
        androidx.compose.foundation.layout.padding
        androidx.compose.foundation.layout.safeDrawingPadding
        androidx.compose.foundation.lazy.LazyColumn
        androidx.compose.foundation.lazy.items
        androidx.compose.material3.ListItem
        androidx.compose.material3.TextButton
        androidx.compose.runtime.getValue
        androidx.compose.runtime.mutableIntStateOf
        androidx.compose.runtime.saveable.rememberSaveable
        androidx.compose.runtime.setValue
        androidx.compose.ui.Modifier
        androidx.compose.ui.unit.dp
    """

    private const val LIST_BODY = """
        private data class Item(val id: Int, val title: String, val detail: String)

        private val entries = (1..30).map { Item(it, "Butir §it", "Rincian untuk butir nomor §it.") }

        @Composable
        private fun App() {
            var selected by rememberSaveable { mutableIntStateOf(0) }
            val item = entries.firstOrNull { it.id == selected }
            if (item == null) {
                LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
                    items(entries, key = { it.id }) { row ->
                        ListItem(headlineContent = { Text(row.title) }, modifier = Modifier.clickable { selected = row.id })
                    }
                }
            } else {
                BackHandler { selected = 0 }
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                    TextButton(onClick = { selected = 0 }) { Text("Kembali") }
                    Text(item.title, style = MaterialTheme.typography.headlineMedium)
                    Text(item.detail, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    """
}
