/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

plugins {
    alias(libs.plugins.agp)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint.plugin)
    alias(libs.plugins.mokkery)
}

tasks.compileLint {
    dependsOn("updateTranslators")
}

val weatherIconPngOutput = layout.buildDirectory.dir("generated/weather-icon-assets")
val generateWeatherIconPngs = tasks.register("generateWeatherIconPngs") {
    val sourceRoot = file("src/main/assets/weather_icons")
    val hillArchiveSource = file("weather-icon-sources/hillandglen-v4-svg.tar.xz.b64")
    inputs.dir(sourceRoot)
    inputs.file(hillArchiveSource)
    outputs.dir(weatherIconPngOutput)
    doLast {
        val outputRoot = weatherIconPngOutput.get().asFile
        outputRoot.deleteRecursively()
        val downloadRoot = layout.buildDirectory.dir("weather-icon-downloads").get().asFile
        downloadRoot.deleteRecursively()
        downloadRoot.mkdirs()

        fun runCommand(vararg command: String) {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            check(process.waitFor() == 0) { "Command failed: " + command.joinToString(" ") + "\n" + output }
        }

        // Hill and Glen v4 artwork is included as a compact, source-controlled SVG archive.
        val hillArchive = downloadRoot.resolve("hillandglen-v4-svg.tar.xz")
        runCommand("bash", "-c", "base64 --decode \"" + hillArchiveSource.absolutePath + "\" > \"" + hillArchive.absolutePath + "\"")
        runCommand("tar", "-xJf", hillArchive.absolutePath, "-C", downloadRoot.absolutePath)
        val hillSvgSource = downloadRoot.walkTopDown()
            .firstOrNull { it.isFile && it.name == "day_clear.svg" }?.parentFile
            ?: error("Hill and Glen SVG source archive is incomplete")
        val hillOutput = outputRoot.resolve("weather_icons/hill_and_glen").apply { mkdirs() }
        val hillSvgFiles = hillSvgSource.listFiles()
            ?.filter { it.isFile && it.extension.equals("svg", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
        check(hillSvgFiles.size == 48) { "Expected 48 Hill and Glen SVGs, found " + hillSvgFiles.size }
        hillSvgFiles.forEach { svg ->
            val png = hillOutput.resolve(svg.nameWithoutExtension + ".png")
            runCommand("rsvg-convert", "-w", "128", "-h", "128", "-o", png.absolutePath, svg.absolutePath)
            check(png.isFile && png.length() > 0L) { "Failed to rasterize Hill and Glen icon " + svg.name }
        }

        // China weather-code artwork is pinned to a fixed upstream commit for reproducible builds.
        val chinaSha = "94ba7ba099ae84126c89c68c0c655db135a8c68d"
        val chinaZip = downloadRoot.resolve("china-weather-icons.zip")
        runCommand("curl", "-fL", "https://github.com/breakstring/WeatherIcons/archive/" + chinaSha + ".zip", "-o", chinaZip.absolutePath)
        runCommand("unzip", "-q", chinaZip.absolutePath, "-d", downloadRoot.absolutePath)
        val chinaSvgSource = downloadRoot.walkTopDown()
            .firstOrNull { it.isFile && it.name == "07.svg" }?.parentFile
            ?: error("China weather-code SVG source archive is incomplete")
        val chinaOutput = outputRoot.resolve("weather_icons/china_codes").apply { mkdirs() }
        val chinaDarkSource = downloadRoot.resolve("china-weather-icons-dark-svg").apply { mkdirs() }
        val chinaSvgFiles = chinaSvgSource.listFiles()
            ?.filter { it.isFile && it.extension.equals("svg", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
        check(chinaSvgFiles.isNotEmpty()) { "No China weather-code SVG source assets found" }
        chinaSvgFiles.forEach { svg ->
            val lightPng = chinaOutput.resolve(svg.nameWithoutExtension + ".png")
            runCommand("rsvg-convert", "-w", "128", "-h", "128", "-o", lightPng.absolutePath, svg.absolutePath)
            check(lightPng.isFile && lightPng.length() > 0L) { "Failed to rasterize China icon " + svg.name }

            // The source artwork uses black strokes; provide a pale-stroke variant for dark UI.
            val darkSvg = chinaDarkSource.resolve(svg.name)
            darkSvg.writeText(svg.readText().replace("#000000", "#EAF1F8").replace("#000", "#EAF1F8"))
            val darkPng = chinaOutput.resolve(svg.nameWithoutExtension + "_dark.png")
            runCommand("rsvg-convert", "-w", "128", "-h", "128", "-o", darkPng.absolutePath, darkSvg.absolutePath)
            check(darkPng.isFile && darkPng.length() > 0L) { "Failed to rasterize dark China icon " + svg.name }
        }
    }
}
/*
Added on top of kotlinOptions to work around this issue:
https://youtrack.jetbrains.com/issue/KTIJ-24311/task-current-target-is-17-and-kaptGenerateStubsProductionDebugKotlin-task-current-target-is-1.8-jvm-target-compatibility-should#focus=Comments-27-6798448.0-0
Updating gradle might fix this, so try again in the future to remove this and run:
./gradlew --rerun-tasks :uhabits-android:kaptGenerateStubsReleaseKotlin
If this doesn't produce any warning, try to remove it.
 */
kotlin {
    jvmToolchain(17)
}

android {
    namespace = "org.isoron.uhabits"
    compileSdk = 36

    sourceSets {
        getByName("main") {
            assets.srcDirs("src/main/assets", "../uhabits-core/assets/main", weatherIconPngOutput.get().asFile)
        }
    }

    defaultConfig {
        versionCode = 20500
        versionName = "2.5.0"
        minSdk = 28
        targetSdk = 36
        applicationId = "com.shizi.habits"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (System.getenv("LOOP_KEY_ALIAS") != null) {
            create("release") {
                keyAlias = System.getenv("LOOP_KEY_ALIAS")
                keyPassword = System.getenv("LOOP_KEY_PASSWORD")
                storeFile = file(System.getenv("LOOP_KEY_STORE"))
                storePassword = System.getenv("LOOP_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguard-rules.txt")
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }

        debug {
            enableUnitTestCoverage = true
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        targetCompatibility(JavaVersion.VERSION_17)
        sourceCompatibility(JavaVersion.VERSION_17)
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures.viewBinding = true
    lint.abortOnError = false
}

tasks.named("preBuild").configure {
    dependsOn(generateWeatherIconPngs)
}

mokkery {
    defaultMockMode.set(dev.mokkery.MockMode.autofill)
    stubs.allowClassInheritance.set(true)
    stubs.allowConcreteClassInstantiation.set(true)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.appIntro)
    implementation(libs.jsr305)
    implementation(libs.kotlin.inject.runtime)
    implementation(libs.guava)
    implementation(libs.ktor.client.android)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.jackson)
    implementation(libs.ktor.client.json)
    implementation(libs.kotlin.stdlib.jdk8)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.appcompat)
    implementation(libs.legacy.preference.v14)
    implementation(libs.legacy.support.v4)
    implementation(libs.material)
    implementation(libs.documentfile)
    implementation(libs.opencsv)
    implementation(libs.konfetti.xml)
    implementation(project(":uhabits-core"))
    ksp(libs.kotlin.inject.compiler)

    androidTestImplementation(libs.annotation)
    androidTestImplementation(libs.kotlin.inject.runtime)
    androidTestImplementation(libs.espresso.contrib)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.ktor.jackson)
    androidTestImplementation(libs.rules)
    androidTestImplementation(libs.uiautomator)

    testImplementation(libs.kotlin.inject.runtime)
    testImplementation(libs.junit.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
