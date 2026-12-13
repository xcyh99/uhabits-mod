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
    inputs.dir(sourceRoot)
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

        val materialSha = "63bd00f3d5a61aec6c278ad14f522b3c44a6858c"
        val openMeteoSha = "0e795d5e6f0919dd4b73347e782c07ecfbc81906"
        val materialZip = downloadRoot.resolve("material-weather-icons.zip")
        val openMeteoZip = downloadRoot.resolve("open-meteo-icons.zip")
        runCommand("curl", "-fL", "https://github.com/M00NJ/material-weather-icons/archive/" + materialSha + ".zip", "-o", materialZip.absolutePath)
        runCommand("curl", "-fL", "https://github.com/engperini/open-meteo-icons/archive/" + openMeteoSha + ".zip", "-o", openMeteoZip.absolutePath)
        runCommand("unzip", "-q", materialZip.absolutePath, "-d", downloadRoot.absolutePath)
        runCommand("unzip", "-q", openMeteoZip.absolutePath, "-d", downloadRoot.absolutePath)

        val materialSource = downloadRoot.resolve("material-weather-icons-" + materialSha + "/Icons")
        val openMeteoSource = downloadRoot.resolve("open-meteo-icons-" + openMeteoSha + "/icons")
        val openMeteoOutput = outputRoot.resolve("weather_icons/open_meteo").apply { mkdirs() }
        val openMeteoCodes = listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99)
        openMeteoCodes.forEach { code ->
            listOf("d", "n").forEach { period ->
                val source = openMeteoSource.resolve(code.toString() + period + ".png")
                check(source.isFile) { "Missing Open-Meteo icon: " + source.absolutePath }
                source.copyTo(openMeteoOutput.resolve(source.name), overwrite = true)
            }
        }

        listOf("qweather", "material_weather").forEach { library ->
            val inputDirectory = if (library == "qweather") sourceRoot.resolve(library) else materialSource
            val outputDirectory = outputRoot.resolve("weather_icons/" + library)
            outputDirectory.mkdirs()
            val svgFiles = inputDirectory.listFiles()
                ?.filter { it.isFile && it.extension.equals("svg", ignoreCase = true) }
                ?.sortedBy { it.name }
                .orEmpty()
            check(svgFiles.isNotEmpty()) { "No " + library + " weather SVG source assets found" }
            svgFiles.forEach { svg ->
                val png = outputDirectory.resolve(svg.nameWithoutExtension + ".png")
                runCommand("rsvg-convert", "-w", "128", "-h", "128", "-o", png.absolutePath, svg.absolutePath)
                check(png.isFile && png.length() > 0L) { "Failed to rasterize " + svg.name }
            }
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
