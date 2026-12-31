package inkleaf.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Applied to every project via `allprojects { apply(plugin = "inkleaf.root-conventions") }`
 * in the root build file (the root itself applies it through its plugins DSL). Registers the
 * checkTestFixtures guard task so it cannot be lost by a module skipping a convention or a
 * convention dropping it. The task collects its own inputs; this plugin only wires it up.
 *
 * Registered as a class-based plugin (gradlePlugin block in build-logic/build.gradle.kts)
 * because precompiled script plugins are only visible to the plugins DSL, not to
 * legacy `apply(plugin = ...)`.
 */
class RootConventionsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        if (project.tasks.names.contains("checkTestFixtures")) return

        project.tasks.register("checkTestFixtures", CheckTestFixturesTask::class.java) {
            group = "verification"
            description = "Fails if this project has src/main code but has no test fixtures (java-test-fixtures plugin or AGP 9+ native)"
        }
        project.pluginManager.withPlugin("base") {
            project.tasks.named("check") {
                dependsOn("checkTestFixtures")
            }
        }
    }
}
