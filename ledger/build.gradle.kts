plugins {
    id("payments.java-conventions")
    `java-library`
    alias(libs.plugins.pitest)
}

dependencies {
    implementation(libs.slf4j.api)
}

// Report only: no threshold, not part of `check`.
pitest {
    pitestVersion = libs.versions.pitest.core
    junit5PluginVersion = libs.versions.pitest.junit5
    targetClasses = setOf("com._0xnekros.payments.ledger.*")
    outputFormats = setOf("HTML", "XML")
    timestampedReports = false
}
