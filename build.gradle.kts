plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.room) apply false
}

// Android merges every library's resources into one namespace, so two modules defining the same
// string name with different text silently shows the wrong text. Fail the build instead.
val checkResourceCollisions by tasks.registering {
    group = "verification"
    description = "Fails if two modules define the same string/plurals name with different values."
    val files = fileTree(rootDir) {
        include("**/src/main/res/values/strings.xml")
        exclude("**/build/**")
    }
    inputs.files(files)
    doLast {
        val pattern = Regex("""<(string|plurals) name="(\w+)"[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
        val seen = mutableMapOf<String, MutableList<Pair<String, String>>>()
        files.forEach { f ->
            val module = f.relativeTo(rootDir).path.substringBefore("/src/main")
            pattern.findAll(f.readText()).forEach { m ->
                seen.getOrPut(m.groupValues[2]) { mutableListOf() } += module to m.groupValues[3].replace(Regex("\\s+"), " ").trim()
            }
        }
        val conflicts = seen.filterValues { list -> list.map { it.second }.distinct().size > 1 }
        if (conflicts.isNotEmpty()) {
            throw GradleException("Resource name collisions:\n" + conflicts.entries.joinToString("\n") { (k, v) -> "  $k: " + v.joinToString { "${it.first}=\"${it.second}\"" } })
        }
    }
}
