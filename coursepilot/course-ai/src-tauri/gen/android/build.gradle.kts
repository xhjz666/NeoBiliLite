buildscript {
    repositories {
        // 阿里云镜像只给本机构建用（国内连 Google / Maven Central 慢）。CI 跑在海外，镜像排在前面
        // 反而多一个会断的环节：2026-11-16 发 v0.4.1 时它回 502，Gradle 把它禁掉后整个构建失败。
        if (System.getenv("CI") == null) {
            maven(url = "https://maven.aliyun.com/repository/public/")
            maven(url = "https://maven.aliyun.com/repository/google/")
        }
        google()
        mavenCentral()
    }
    dependencies {
        // v3.7.3：与 NeoBiliLite 主工程对齐（Kotlin 2.2 + Compose 编译器 + KSP + AGP 8.13）。
        // 内嵌的 CoursePilot Kotlin 代码由同一 Kotlin 2.2 编译器编译，语言向后兼容。
        classpath("com.android.tools.build:gradle:8.13.2")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21")
        classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.2.21")
        classpath("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.2.21-2.0.4")
    }
}

allprojects {
    repositories {
        // 阿里云镜像只给本机构建用（国内连 Google / Maven Central 慢）。CI 跑在海外，镜像排在前面
        // 反而多一个会断的环节：2026-11-16 发 v0.4.1 时它回 502，Gradle 把它禁掉后整个构建失败。
        if (System.getenv("CI") == null) {
            maven(url = "https://maven.aliyun.com/repository/public/")
            maven(url = "https://maven.aliyun.com/repository/google/")
        }
        google()
        mavenCentral()
    }
}

tasks.register("clean").configure {
    delete("build")
}
