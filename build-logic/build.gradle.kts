plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
    compileOnly(libs.compose.compiler.gradle.plugin)
    compileOnly(libs.metro.gradle.plugin)
    compileOnly(libs.android.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("kmpLibrary") {
            id = "assister.kmp.library"
            implementationClass = "KmpLibraryConventionPlugin"
        }
        register("kmpCompose") {
            id = "assister.kmp.compose"
            implementationClass = "KmpComposeConventionPlugin"
        }
        register("desktopApplication") {
            id = "assister.desktop.application"
            implementationClass = "DesktopApplicationConventionPlugin"
        }
        register("metro") {
            id = "assister.metro"
            implementationClass = "MetroConventionPlugin"
        }
        register("featureApi") {
            id = "assister.feature.api"
            implementationClass = "FeatureApiConventionPlugin"
        }
        register("featureImpl") {
            id = "assister.feature.impl"
            implementationClass = "FeatureImplConventionPlugin"
        }
        register("featureUi") {
            id = "assister.feature.ui"
            implementationClass = "FeatureUiConventionPlugin"
        }
    }
}
