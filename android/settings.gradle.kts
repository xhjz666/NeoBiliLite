// 国内本机构建走阿里云镜像；CI（海外 runner）直接走官方仓库，
// 避免镜像同步延迟 / 502 导致插件解析失败（v3.7.3 CI 踩过 KSP marker 找不到）。
val useMirror = System.getenv("CI") == null

pluginManagement {
    repositories {
        val useMirror = System.getenv("CI") == null
        if (useMirror) {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val useMirror = System.getenv("CI") == null
        if (useMirror) {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "NeoBiliLite"
include(":app")
