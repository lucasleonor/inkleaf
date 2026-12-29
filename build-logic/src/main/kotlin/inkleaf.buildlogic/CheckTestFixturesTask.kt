package inkleaf.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

/**
 * Fails the build if the module has src/main code but has no test fixtures. Test fixtures
 * come from the java-test-fixtures plugin (JVM modules) or natively from AGP 9+ (Android
 * modules create the testFixtures source set themselves, so applying java-test-fixtures there
 * conflicts). Collects its own inputs at instantiation time (tasks are realized after the
 * module's plugins block has run, and project state must not be read at execution time under
 * the configuration cache).
 */
abstract class CheckTestFixturesTask : DefaultTask() {
    @get:Internal
    val modulePath: String = project.path

    @get:Internal
    val mainSrcExists: Boolean =
        project.file("src/main/kotlin").exists() || project.file("src/main/java").exists()

    @get:Internal
    val hasTestFixtures: Boolean =
        project.plugins.hasPlugin("java-test-fixtures") ||
            project.configurations.names.contains("testFixturesImplementation")

    @TaskAction
    fun check() {
        if (mainSrcExists && !hasTestFixtures) {
            throw GradleException(
                "Module $modulePath has src/main code but no test fixtures " +
                    "(JVM: apply id(\"java-test-fixtures\"); Android under AGP 9+: provided natively)."
            )
        }
    }
}
