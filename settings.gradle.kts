pluginManagement {
    repositories {
        google {
            url = uri("https://maven.aliyun.com/repository/google")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            url = uri("https://maven.aliyun.com/repository/google")
        }
        mavenCentral()
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        // 本机 ~/.m2 有缓存时优先命中；没有则照常走上面的远程仓库
        mavenLocal()
    }
}
rootProject.name = "CTimer2"
include(":app")
