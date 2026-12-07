// ToxissRegen: arena regeneration for the Toxiss suite (was Blossom by Darkxx14).
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") { name = "papermc" }
        maven("https://repo.extendedclip.com/releases/") {
            name = "placeholderapi"
            content { includeGroup("me.clip") }
        }
        // toxiss-core-api when ToxissCore is not checked out next to this repo (publish it with :api:publishToMavenLocal).
        mavenLocal { content { includeGroup("site.mrmacaw.toxiss") } }
    }
}

rootProject.name = "ToxissRegen"

// Build against the ToxissCore sources when the ToxissCore repo is next to this one.
if (file("../ToxissCore/ToxissCore/settings.gradle.kts").exists()) {
    includeBuild("../ToxissCore/ToxissCore") {
        dependencySubstitution {
            substitute(module("site.mrmacaw.toxiss:toxiss-core-api")).using(project(":api"))
        }
    }
}
