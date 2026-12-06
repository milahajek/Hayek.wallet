plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.milahajek.hayek"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.milahajek.hayek"
        minSdk = 30
        targetSdk = 36
        versionCode = 95
        versionName = "1.30.12"
        // Sestavení pro Google Play (./gradlew bundleRelease -Pplay): sekce „Podpořit vývoj“ jen s QR kódem
        // a adresou, bez tlačítka „Přispět“ (pravidla Play pro platby v aplikacích). Verze z GitHubu ho má dál.
        buildConfigField("boolean", "PLAY", project.hasProperty("play").toString())
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // Podepisuje se jen tehdy, když je k dispozici klíč autora (není součástí repozitáře).
    // Bez něj (např. na sestavovacím serveru F-Droidu) vznikne nepodepsané APK.
    val keystore = rootProject.file("release.jks")
    val ksPass = System.getenv("KS_PASS")
    val canSign = keystore.exists() && !ksPass.isNullOrEmpty()
    signingConfigs {
        if (canSign) create("release") {
            storeFile = keystore
            storePassword = ksPass
            keyAlias = "wallet"
            keyPassword = ksPass
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (canSign) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true; all {
        it.systemProperty("roborazzi.test.record", "true"); it.maxHeapSize = "3g"
        // JUnit 5 kvůli fuzz testům (Jazzer); dosavadní testy JUnit 4 spouští engine „vintage“.
        it.useJUnitPlatform()
        // Fuzz testy běží zvlášť (úloha fuzzTest níže): Jazzer instrumentuje třídy aplikace pro celé JVM
        // a testy s Robolectricem by pak v tomtéž procesu padaly na NoClassDefFoundError.
        it.exclude("**/*FuzzTest*")
    } } }
    packaging { jniLibs { useLegacyPackaging = true } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Fuzz testy (Jazzer) ve vlastním JVM. Bez JAZZER_FUZZ jen zopakují uložené vstupy (součást ./gradlew test);
// fuzzování jednoho cíle: JAZZER_FUZZ=1 ./gradlew fuzzTest --tests 'io.github.milahajek.hayek.Bip21FuzzTest.qrArbitrary'
val fuzzTest = tasks.register<Test>("fuzzTest") {
    description = "Fuzz testy (Jazzer): parser QR / BIP21 a částek."
    group = "verification"
    val unit = tasks.getByName<Test>("testDebugUnitTest")
    testClassesDirs = unit.testClassesDirs
    classpath = unit.classpath
    useJUnitPlatform()
    include("**/*FuzzTest*")
    maxHeapSize = "3g"
    System.getenv("JAZZER_FUZZ")?.let { environment("JAZZER_FUZZ", it) }
}
tasks.matching { it.name == "test" }.configureEach { dependsOn(fuzzTest) }

dependencies {
    // Skutečná BDK i v testech na počítači (SeedVectorsTest) – stejný zdrojový kód jako androidová knihovna.
    testImplementation("org.bitcoindevkit:bdk-jvm:3.1.1")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.79.0")
    testImplementation("junit:junit:4.13.2")
    // Fuzz testy (Jazzer) běží na JUnit 5; starší testy JUnit 4 dál přes junit-vintage-engine.
    testImplementation("com.code-intelligence:jazzer-junit:0.30.0")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter-api")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.json:json:20260814")
    testImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.ext:junit:1.2.1")
    implementation("org.bitcoindevkit:bdk-android:3.1.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-camera2:1.5.3")
    implementation("androidx.camera:camera-lifecycle:1.5.3")
    implementation("androidx.camera:camera-view:1.5.3")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.11.2")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
