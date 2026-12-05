// No plugins are declared here on purpose. Declaring the Kotlin plugin at the root puts it in a parent
// classloader that cannot see AGP (loaded by :app), and AGP 9's built-in Kotlin then fails with
// "Could not generate a decorated class for type KotlinAndroidTarget ... BaseVariant".
// Each module applies its own plugins; `-PcoreOnly=true` builds never resolve AGP.
