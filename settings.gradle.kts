pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "stablecoin-payments"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}
include("ledger", "app")
