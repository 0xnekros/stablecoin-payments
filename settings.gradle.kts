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


// TODO(T6): ship it.
//   - a second ./gradlew build: "Configuration cache entry reused" and every task UP-TO-DATE
//   - git status: only sources and build files, nothing under build/, .gradle/ or .kotlin/
//   - no TODO( blocks left (grep -rn "TODO(" --include=*.kts --include=*.toml .)
//   - one commit: "Step 3 skeleton: ledger + app, build-logic, Boot 4.2.0"
