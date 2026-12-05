pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

rootProject.name = "GitDailer"

include(":app")
include(":core:model")
include(":core:common")
include(":core:smartdial")
include(":core:phonenumber")
include(":core:designsystem")
include(":core:ui")
include(":core:ai")
include(":core:recording")
include(":feature:calls")
include(":feature:contacts")
include(":feature:incall")
include(":feature:settings")
include(":feature:memory")
include(":feature:assistant")
include(":data:preferences")
include(":data:local")
include(":data:memory")
include(":data:sim")
include(":data:contacts")
include(":data:calllog")
include(":data:blocking")
include(":data:drive")
include(":data:account")
include(":domain:protection")
include(":domain:memory")
include(":telecom:core")
include(":telecom:service")
include(":wear")
