package com.tvguide.app.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TitleRulesTest {
    // Shared with the pipeline's tests/test_titles.py.
    private val cases = Json.parseToJsonElement(File("../../tests/title_cases.json").readText()).jsonObject

    private fun titles(key: String) = cases.getValue(key).jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun sharedCases() {
        titles("unnamed").forEach { assertTrue(it, TitleRules.isUnnamed(it)) }
        titles("named").forEach { assertFalse(it, TitleRules.isUnnamed(it)) }
    }
}
