package com.inkleaf.app.ci.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import com.inkleaf.app.MainActivity
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import dagger.hilt.android.testing.HiltAndroidRule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import javax.inject.Inject

/**
 * Base for all Compose UI integration tests: isolated Hilt in-memory DB (via [TestDataModule]),
 * seed BEFORE the activity start, then manual launch. Subclasses seed in @Before via [seedServers]
 * and call [launch]. Selection via visible UI texts (no testTags except reader roots).
 */
abstract class UiTestBase {

    @get:Rule(order = 0) val hiltRule = HiltAndroidRule(this)
    @get:Rule(order = 1) val composeRule = createEmptyComposeRule()

    @Inject lateinit var servers: ServerRepository

    private var scenario: ActivityScenario<MainActivity>? = null

    /** Injects the Hilt graph. Call in @Before BEFORE seeding. */
    fun inject() = hiltRule.inject()

    fun seedServers(vararg configs: ServerConfig) =
        runBlocking { configs.forEach { servers.save(it) } }

    /** Launches MainActivity — only call AFTER seeding. */
    fun launch() { scenario = ActivityScenario.launch(MainActivity::class.java) }

    /**
     * Closes the activity after each test. Without this, every test `MainActivity` leaks across
     * the whole suite; a still active (animating/loading) activity keeps the process-global
     * Compose Espresso idling resource permanently "busy" → later tests throw
     * `ComposeNotIdleException` on their first interaction. Closing destroys the Compose owner
     * and releases the idling resource.
     */
    @After fun closeActivity() {
        scenario?.close()
        scenario = null
    }
}
