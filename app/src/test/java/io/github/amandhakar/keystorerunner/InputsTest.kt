package io.github.amandhakar.keystorerunner

import io.github.amandhakar.keystorerunner.data.Inputs
import io.github.amandhakar.keystorerunner.data.KeyForm
import io.github.amandhakar.keystorerunner.data.RunRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputsTest {
    private val good = KeyForm(
        targetRepo = "aman-dhakar-191/Sonique",
        alias = "sonique",
        commonName = "Aman Dhakar",
        country = "IN",
        validityYears = "100",
    )

    @Test fun aliasComesFromRepoName() {
        assertEquals("sonique", Inputs.aliasFor("aman-dhakar-191/Sonique"))
        assertEquals("keystore-runner", Inputs.aliasFor("aman/Keystore Runner"))
        assertEquals("", Inputs.aliasFor(""))
    }

    @Test fun goodFormHasNoErrors() = assertTrue(Inputs.errors(good).isEmpty())

    @Test fun badValuesAreCaught() {
        val errors = Inputs.errors(
            good.copy(targetRepo = "Sonique", alias = "a,b", commonName = "A=B", country = "in", validityYears = "10"),
        )
        assertEquals(setOf("targetRepo", "alias", "commonName", "country", "validityYears"), errors.keys)
    }

    @Test fun overwriteNeedsATargetRepo() {
        assertTrue("overwrite" in Inputs.errors(good.copy(targetRepo = "", overwrite = true)))
        assertFalse("overwrite" in Inputs.errors(good.copy(overwrite = true)))
    }

    @Test fun workflowInputsMatchTheGenerator() {
        assertEquals(
            mapOf(
                "alias" to "sonique",
                "common_name" to "Aman Dhakar",
                "country" to "IN",
                "validity_years" to "100",
                "target_repo" to "aman-dhakar-191/Sonique",
                "overwrite" to "false",
            ),
            Inputs.workflowInputs(good),
        )
        val noTarget = Inputs.workflowInputs(good.copy(targetRepo = "", organization = "Noctan"))
        assertFalse("target_repo" in noTarget)
        assertEquals("Noctan", noTarget["organization"])
    }

    @Test fun statusTextFollowsTheRun() {
        val r = RunRecord("o/g", "generate.yml", "a", "o/t", startedAt = 1_000, previousRunId = 5)
        assertEquals("Starting…", r.statusText(2_000))
        assertEquals("Waiting for a GitHub runner…", r.copy(runId = 6, status = "queued").statusText(2_000))
        assertEquals("Running…", r.copy(runId = 6, status = "in_progress").statusText(2_000))
        val done = r.copy(runId = 6, status = "completed", conclusion = "success")
        assertTrue(done.statusText(2_000).startsWith("Key ready"))
        assertTrue(done.statusText(done.backupExpiresAt + 1).contains("expired"))
        assertTrue(r.copy(runId = 6, status = "completed", conclusion = "failure").statusText().startsWith("Failed"))
    }
}
