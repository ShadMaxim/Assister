plugins {
    alias(libs.plugins.assister.kmp.library)
    alias(libs.plugins.assister.metro)
}

kotlin {
    sourceSets {
        all {
            languageSettings.optIn("kotlin.uuid.ExperimentalUuidApi")
        }
        commonMain.dependencies {
            implementation(projects.shared.domain.api)
            implementation(projects.shared.core.auth)
            implementation(projects.shared.core.database)
            implementation(projects.shared.core.coroutines)
            implementation(projects.shared.core.time)
            implementation(projects.shared.core.startup)
            implementation(projects.shared.core.system.api)
            implementation(projects.shared.core.platform.api)
            implementation(libs.kotlinx.serialization.json)
        }
        val jvmAndAndroidMain by creating {
            dependsOn(commonMain.get())
            dependencies { implementation(libs.okhttp) }
        }
        desktopMain { dependsOn(jvmAndAndroidMain) }
        androidMain { dependsOn(jvmAndAndroidMain) }
        named("desktopTest") {
            dependencies {
                implementation(libs.coroutines.test)
                implementation(libs.kotlinx.serialization.json)
                // Тесты миграций готовят базы старых версий напрямую через JDBC.
                implementation(libs.sqlite.jdbc)
                // Реальный расчёт и use case закрытия недели проверяются на базе Room.
                implementation(projects.shared.domain.impl)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("assister.schemaV8", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/8.json").absolutePath)
    systemProperty("assister.schemaV7", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/7.json").absolutePath)
    systemProperty("assister.schemaV6", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/6.json").absolutePath)
    systemProperty("assister.schemaV5", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/5.json").absolutePath)
    systemProperty("assister.schemaV4", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/4.json").absolutePath)
    systemProperty("assister.schemaV3", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/3.json").absolutePath)
    systemProperty("assister.schemaV2", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/2.json").absolutePath)
    systemProperty("assister.schemaV1", rootProject.file("shared/core/database/schemas/app.assister.core.database.AssisterDatabase/1.json").absolutePath)
}
