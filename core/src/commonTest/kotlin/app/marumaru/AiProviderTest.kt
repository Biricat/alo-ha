package app.marumaru

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiProviderTest {
    // Saved AI settings store these names: renaming or dropping one would lose people's keys.
    @Test fun savedNamesStay() = assertEquals(
        listOf("OnDevice", "Gemini", "Anthropic", "OpenAI", "OpenRouter", "Mistral", "OpenCode", "Custom"),
        AiProvider.entries.map { it.name },
    )

    @Test fun removedOnesStillLoadButAreNotOffered() {
        val saved = json.decodeFromString<List<AiConfig>>("""[{"provider":"OpenCode","apiKey":"k","model":"m"}]""")
        assertEquals(AiProvider.OpenCode, saved.single().provider)
        assertTrue(AiProvider.OpenCode !in AiProvider.offered && AiProvider.Custom !in AiProvider.offered && AiProvider.OnDevice !in AiProvider.offered)
        assertEquals(listOf(AiProvider.Gemini, AiProvider.Anthropic, AiProvider.OpenAI, AiProvider.OpenRouter, AiProvider.Mistral), AiProvider.offered)
    }
}
