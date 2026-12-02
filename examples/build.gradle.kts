import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    application
}

dependencies {
    // In your own app: implementation("et.alad:alad-kotlin:0.1.0")
    implementation(project(":"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

application {
    // ./gradlew :examples:run                      -> example shop
    // ./gradlew :examples:run -Pexample=QuickstartKt -> quickstart
    mainClass.set((findProperty("example") as String?) ?: "ShopKt")
}
