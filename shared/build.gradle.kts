plugins { kotlin("multiplatform"); id("org.jetbrains.compose"); id("org.jetbrains.kotlin.plugin.compose") }
kotlin {
 jvm("desktop")
 iosArm64()
 iosSimulatorArm64()
 sourceSets {
  commonMain.dependencies { implementation(compose.runtime); implementation(compose.foundation); implementation(compose.material3); implementation(compose.ui) }
  commonTest.dependencies { implementation(kotlin("test")) }
 }
}
