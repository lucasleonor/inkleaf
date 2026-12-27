package inkleaf.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

abstract class CheckTestFixturesTask : DefaultTask() {
    @get:Input
    abstract val mainSrcExists: Property<Boolean>

    @get:Input
    abstract val hasTestFixturesPlugin: Property<Boolean>

    @Internal
    val modulePath: String = project.path

    @TaskAction
    fun check() {
        if (mainSrcExists.get() && !hasTestFixturesPlugin.get()) {
            throw GradleException(
                "Module $modulePath has src/main code but lacks the java-test-fixtures plugin (apply id(\"java-test-fixtures\"))."
            )
        }
    }
}
