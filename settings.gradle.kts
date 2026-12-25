pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Campora"
include(":app")
if(providers.gradleProperty("campusBenchmark").orNull=="true") include(":macrobenchmark")
