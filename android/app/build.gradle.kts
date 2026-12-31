plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing is supplied by the environment so every build is signed with the
// same key. See "Signing the release APK" in the README for the keystore and secrets.
val releaseKeystorePath: String? = System.getenv("CALTRACKER_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val releaseKeystorePassword: String? = System.getenv("CALTRACKER_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias: String? = System.getenv("CALTRACKER_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword: String? = System.getenv("CALTRACKER_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasReleaseSigning = releaseKeystorePath != null && releaseKeystorePassword != null &&
    releaseKeyAlias != null && releaseKeyPassword != null

// versionCode has to grow with every published build or Android will not accept it
// as an update. CI passes the workflow run number; local builds fall back to 2.
val buildVersionCode: Int = System.getenv("CALTRACKER_VERSION_CODE")?.toIntOrNull() ?: 2
val buildVersionName: String = System.getenv("CALTRACKER_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "0.2.0"

android {
    namespace = "com.onlynaren.openmycaltracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.utkarshh20.caltracker"
        minSdk = 26
        targetSdk = 35
        versionCode = buildVersionCode
        versionName = buildVersionName

        // ML Kit's barcode scanner ships a native library per ABI, and two of the four are for
        // emulators and Chromebooks, not phones. Shipping only the ARM ABIs takes about 11 MB of
        // native code out of the APK; every Android phone that can run this app is arm64 or armv7.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // R8 and the resource shrinker. Without them the APK carried the whole of Compose and
            // every icon in material-icons-extended (this app uses sixteen), and the dex alone was
            // 48 MB. See proguard-rules.pro for the few things that must survive.
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    // Roborazzi renders the Compose screens on the JVM (no emulator), so the
    // design pass has real pixels behind it instead of a claim. The unit tests
    // need the merged resources and a manifest for that to work.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    // The prep-scaling fixture is shared with the web test, so the unit tests read the one file at
    // the repo root instead of keeping a second copy here. It lands on the test classpath as
    // /prep-scaling-parity.json.
    sourceSets {
        getByName("test") {
            resources.srcDir("../../shared")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.11.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // Camera barcode scanning. ML Kit's barcode model ships inside the APK (assets/mlkit_barcode_models
    // plus the native barhopper libs), so a scan works with the network off; CameraX feeds it frames
    // and gives us the preview, the torch and "another app has the camera" reporting.
    val cameraX = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("androidx.camera:camera-mlkit-vision:$cameraX")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // CameraX returns ListenableFuture from ProcessCameraProvider.getInstance() and
    // CameraControl.enableTorch(), but guava, which owns that interface, reaches the build only on
    // the runtime classpath, so the compiler cannot see the type. It is already packaged by another
    // dependency, so it is compile-only here: no duplicate class, no extra weight in the APK.
    compileOnly("com.google.guava:guava:31.1-android")
    implementation("androidx.health.connect:connect-client:1.1.0-alpha11")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // The backup file is shared with the web app, so its round trip is tested on a plain JVM
    // (src/test). Android ships org.json at runtime, but the unit tests only see the stubbed
    // android.jar, so the real implementation has to be on the test classpath.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // Screenshot tests: Robolectric renders on the JVM, Roborazzi writes the PNG.
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.32.2")
}

// Robolectric downloads its android-all jars from Maven Central the first time a test asks for
// an SDK, and when that download fails the whole suite fails with it - three times in one day on
// CI, always fixed by a re-run. The jars are resolved by Gradle instead, which retries and keeps
// them in its cache, then copied next to the tests so Robolectric runs offline against a fixed
// copy and never reaches the network during a test run.
// One configuration per jar: both artifacts share a group and name, so a single configuration
// would resolve to the newest version only and leave SDK 34 without its jar.
val robolectricSdk34: Configuration by configurations.creating
val robolectricSdk35: Configuration by configurations.creating
dependencies {
    robolectricSdk34("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
    robolectricSdk35("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}

val syncRobolectricDeps = tasks.register<Sync>("syncRobolectricDeps") {
    description = "Copies the android-all jars Robolectric needs into the build directory."
    from(robolectricSdk34)
    from(robolectricSdk35)
    into(layout.buildDirectory.dir("robolectric-deps"))
}

// Print each unit test in the CI log. A green run on its own does not say the suite ran, and the
// backup round trip is the only guard on the file both apps share.
tasks.withType<Test>().configureEach {
    dependsOn(syncRobolectricDeps)
    // Offline: the jars come from the task above, never from a download during the test run.
    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        layout.buildDirectory.dir("robolectric-deps").get().asFile.absolutePath
    )
    testLogging {
        events("passed", "failed", "skipped")
        // The perf tests measure and print rather than assert, so their numbers have to reach the
        // CI log; without this they are only in the HTML report, which the run does not keep.
        showStandardStreams = true
    }
    // Roborazzi only records when the test JVM sees the property, so forward the
    // Gradle one: ./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true
    System.getProperty("roborazzi.test.record")?.let { systemProperty("roborazzi.test.record", it) }
    (project.findProperty("roborazzi.test.record") as String?)?.let {
        systemProperty("roborazzi.test.record", it)
    }
}

// Refuse to produce a debug-signed release APK: a different signer on each build
// makes Android reject the update with "App not installed".
gradle.taskGraph.whenReady {
    val buildingRelease = allTasks.any { task ->
        task.name.startsWith("assemble") && task.name.contains("Release")
    }
    if (buildingRelease && !hasReleaseSigning) {
        throw GradleException(
            "Release signing is not configured. Set CALTRACKER_KEYSTORE_PATH, " +
                "CALTRACKER_KEYSTORE_PASSWORD, CALTRACKER_KEY_ALIAS and CALTRACKER_KEY_PASSWORD " +
                "(see README, 'Signing the release APK'). Refusing to build a debug-signed release APK."
        )
    }
}
