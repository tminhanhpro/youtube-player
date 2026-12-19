plugins {
    // Plugin Android (AGP 8.7.3) duoc nap tu buildSrc/build.gradle.kts nen KHONG khai bao version o day.
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("com.google.protobuf") version "0.10.1" apply false
}
