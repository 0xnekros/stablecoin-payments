plugins {
    id("payments.java-conventions")
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(project(":ledger"))
    implementation(libs.spring.boot.starter)
    testImplementation(libs.spring.boot.starter.test)
}

