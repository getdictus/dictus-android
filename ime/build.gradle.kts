plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "dev.pivisolutions.dictus.ime"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        baseline = file("lint-baseline.xml")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// Files the tests read from the source tree, in this module and outside it. Declared so that a
// change to one reruns the tests instead of reusing a cached result.
tasks.withType<Test>().configureEach {
    inputs.files(
        "src/main/AndroidManifest.xml",
        fileTree("src/main/assets"),
        fileTree("src/main/res"),
        rootProject.fileTree("trie/src/main/assets") { include("*_spellcheck.dict") },
        rootProject.fileTree("core/src/main/res") { include("values*/strings.xml") },
        rootProject.fileTree("tools/keyboard-bench/corpus"),
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    // ImeDeclarationTest fails if any code under `*/src/main` names InputMethodSubtype, module or
    // not. Only the files that do are inputs, so another change in :app does not rerun the tests
    // of this module. Gradle stops at the directories the pattern cannot match.
    inputs.files(
        rootProject.fileTree(rootProject.projectDir) { include("*/src/main/**/*.kt") }
            .filter { it.readText().contains("InputMethodSubtype") },
    ).withPathSensitivity(PathSensitivity.RELATIVE)

    // TwoThumbCorpusTest's report, one per variant. An output, so a cached result brings it back.
    // Deleted first: a run that filters that test out must not cache an older report as its own.
    val report = layout.buildDirectory.file("reports/443/$name/two-thumb-corpus.tsv")
    outputs.file(report).withPropertyName("twoThumbReport")
    systemProperty("dictus.twoThumbReport", report.get().asFile.relativeTo(projectDir).path)
    doFirst { report.get().asFile.delete() }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":trie"))
    implementation(libs.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.timber)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.service)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.savedstate)
    implementation(libs.core.ktx)

    testImplementation(libs.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.compose.ui.test.manifest)
}
