// Android plugins are applied only inside :app so that `-PcoreOnly=true`
// builds never need to resolve AGP from Google Maven.
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
