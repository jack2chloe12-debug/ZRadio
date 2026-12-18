plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
}

// Windows test workers may fail to load classes from non-ASCII paths.
providers.gradleProperty("zradioBuildRoot").orNull?.let { output ->
    subprojects { layout.buildDirectory.set(rootProject.file(output).resolve(name)) }
}
