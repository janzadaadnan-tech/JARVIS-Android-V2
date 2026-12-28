package com.jarvis.assistant.visual

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneScriptParserTest {

    private val goodScript = """
        STYLE: Painted, warm light, consistent dinosaur design
        SCENE 1
        KIND: fact
        TITLE: The valley wakes
        EXPLANATION: Sauropods graze in a river valley at dawn.
        NARRATION: The valley is waking up. Herds move toward the water.
        IMAGE: A herd of sauropods at a river at dawn
        SCENE 2
        KIND: hypothetical
        TITLE: A city changes
        EXPLANATION: What would happen if the herd reached a town.
        NARRATION: Now imagine the herd reaches the town.
        IMAGE: A sauropod beside a small town
    """.trimIndent()

    @Test fun parsesStyleAndScenesInOrder() {
        val script = SceneScriptParser.parse(goodScript)
        assertEquals("Painted, warm light, consistent dinosaur design", script.style)
        assertEquals(2, script.scenes.size)
        assertEquals("The valley wakes", script.scenes[0].title)
        assertEquals("A city changes", script.scenes[1].title)
    }

    @Test fun keepsFactAndHypotheticalLabels() {
        val script = SceneScriptParser.parse(goodScript)
        assertEquals(SceneKind.FACT, script.scenes[0].kind)
        assertEquals(SceneKind.HYPOTHETICAL, script.scenes[1].kind)
    }

    @Test fun unknownOrMissingKindIsLabelledHypothetical() {
        val script = SceneScriptParser.parse("SCENE 1\nTITLE: T\nNARRATION: N\nIMAGE: I")
        assertEquals(SceneKind.HYPOTHETICAL, script.scenes.single().kind)
        assertEquals(SceneKind.FICTION, SceneKind.parse("Fiction"))
    }

    @Test fun skipsScenesMissingTitleNarrationOrImage() {
        val reply = """
            SCENE 1
            TITLE: Complete
            NARRATION: Spoken text
            IMAGE: A picture
            SCENE 2
            TITLE: No narration
            IMAGE: A picture
            SCENE 3
            NARRATION: No title
            IMAGE: A picture
        """.trimIndent()
        val script = SceneScriptParser.parse(reply)
        assertEquals(listOf("Complete"), script.scenes.map { it.title })
    }

    @Test fun capsSceneCount() {
        val reply = (1..12).joinToString("\n") {
            "SCENE $it\nTITLE: T$it\nNARRATION: N$it\nIMAGE: I$it"
        }
        assertEquals(SceneScriptParser.MAX_SCENES, SceneScriptParser.parse(reply).scenes.size)
    }

    @Test fun fallsBackToDefaultStyleWhenMissing() {
        val script = SceneScriptParser.parse("SCENE 1\nTITLE: T\nNARRATION: N\nIMAGE: I")
        assertEquals(SceneScriptParser.DEFAULT_STYLE, script.style)
    }

    @Test fun toleratesMarkdownBold() {
        val script = SceneScriptParser.parse("**SCENE 1**\n**TITLE:** Bold title\n**NARRATION:** Spoken\n**IMAGE:** Picture")
        assertEquals("Bold title", script.scenes.single().title)
    }

    @Test fun emptyOrGarbageReplyHasNoScenes() {
        assertTrue(SceneScriptParser.parse("Sorry, I cannot help with that.").scenes.isEmpty())
    }

    @Test fun topicIsExtractedFromVisualStoryCommands() {
        assertEquals("dinosaurs", SceneScriptParser.topicFrom("visual story dinosaurs"))
        assertEquals("the moon landing", SceneScriptParser.topicFrom("visual story about the moon landing"))
        assertEquals("black holes", SceneScriptParser.topicFrom("JARVIS visual story: black holes"))
    }

    @Test fun ordinaryMessagesAreNotVisualStories() {
        assertNull(SceneScriptParser.topicFrom("what is the weather"))
        assertNull(SceneScriptParser.topicFrom("visual story"))
    }

    @Test fun imagePromptKeepsSharedStyleAndForbidsText() {
        val scene = StoryScene(
            id = "s1", number = 1, title = "T", kind = SceneKind.FACT,
            explanation = "E", narrative = "N", imagePrompt = "A herd at dawn"
        )
        val prompt = SceneScriptParser.imagePromptFor(scene, "Painted, warm light")
        assertTrue(prompt.startsWith("Painted, warm light."))
        assertTrue(prompt.contains("A herd at dawn"))
        assertTrue(prompt.contains("No text"))
        assertFalse(prompt.contains("SCENE"))
    }
}
