plugins {
    kotlin("jvm") version "2.0.20"
    application
}

application { mainClass.set("MainKt") }

// Teruskan keyboard ke program (dipakai saat dijalankan di terminal interaktif).
tasks.named<JavaExec>("run") { standardInput = System.`in` }
