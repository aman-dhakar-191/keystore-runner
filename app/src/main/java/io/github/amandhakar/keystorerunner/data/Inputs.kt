package io.github.amandhakar.keystorerunner.data

/** What the Generate signing key workflow asks for. Rules match the generator's own checks. */
data class KeyForm(
    val targetRepo: String = "",
    val alias: String = "",
    val commonName: String = "",
    val organization: String = "",
    val country: String = "IN",
    val validityYears: String = "100",
    val overwrite: Boolean = false,
)

object Inputs {
    private val ALIAS = Regex("^[A-Za-z0-9._-]{1,64}$")
    private val NAME = Regex("^[A-Za-z0-9 .@'()&-]{1,64}$")
    private val COUNTRY = Regex("^[A-Z]{2}$")
    val REPO = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    /** A key alias made from a repo name: "aman/Keystore Runner" -> "keystore-runner". */
    fun aliasFor(repo: String): String =
        repo.trim().substringAfterLast('/').lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "-").trim('-').take(64)

    /** Problems with the form, keyed by field name. Empty when it can be sent. */
    fun errors(form: KeyForm): Map<String, String> {
        val errors = linkedMapOf<String, String>()
        val target = form.targetRepo.trim()
        if (target.isNotEmpty() && !REPO.matches(target)) errors["targetRepo"] = "Use owner/repo, like aman-dhakar-191/Sonique."
        if (!ALIAS.matches(form.alias.trim())) errors["alias"] = "Letters, digits, '.', '_' and '-' only."
        if (!NAME.matches(form.commonName.trim())) errors["commonName"] = "Needed. No commas, '=' or '\\'."
        if (form.organization.isNotBlank() && !NAME.matches(form.organization.trim())) {
            errors["organization"] = "No commas, '=' or '\\'."
        }
        if (!COUNTRY.matches(form.country.trim())) errors["country"] = "Two capital letters, like IN."
        val years = form.validityYears.trim().toIntOrNull()
        if (years == null || years !in 25..100) errors["validityYears"] = "25 to 100 years."
        if (form.overwrite && target.isEmpty()) errors["overwrite"] = "Overwrite only applies with a target repo."
        return errors
    }

    /** The workflow_dispatch inputs. Every value is a string; optional ones are left out when blank. */
    fun workflowInputs(form: KeyForm): Map<String, String> = buildMap {
        put("alias", form.alias.trim())
        put("common_name", form.commonName.trim())
        if (form.organization.isNotBlank()) put("organization", form.organization.trim())
        put("country", form.country.trim())
        put("validity_years", form.validityYears.trim())
        if (form.targetRepo.isNotBlank()) put("target_repo", form.targetRepo.trim())
        put("overwrite", form.overwrite.toString())
    }
}
