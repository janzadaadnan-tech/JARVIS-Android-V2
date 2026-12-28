package com.jarvis.assistant.visual

/** Image generation state for one scene. */
enum class AssetStatus { IDLE, LOADING, READY, FAILED }

/** Narration playback state for the story. */
enum class NarrationState { IDLE, LOADING, PLAYING, PAUSED, FAILED }

/** Whether a scene is established fact, invented fiction, or a hypothetical simulation. */
enum class SceneKind(val label: String) {
    FACT("Fact"),
    FICTION("Fiction"),
    HYPOTHETICAL("Hypothetical");

    companion object {
        fun parse(raw: String?): SceneKind {
            val value = raw.orEmpty().lowercase()
            return when {
                value.contains("fiction") -> FICTION
                value.contains("fact") -> FACT
                else -> HYPOTHETICAL
            }
        }
    }
}

enum class StoryPhase { WRITING, IMAGES, READY, FAILED }

data class StoryScene(
    val id: String,
    val number: Int,
    val title: String,
    val kind: SceneKind,
    val explanation: String,
    val narrative: String,
    val imagePrompt: String,
    val imageStatus: AssetStatus = AssetStatus.IDLE,
    val imageBytes: ByteArray? = null,
    val imageError: String? = null
)

/** One visual experience shown inline in the chat. Lives in memory for this app session only. */
data class VisualStory(
    val id: String,
    val topic: String,
    val visualStyle: String,
    val scenes: List<StoryScene> = emptyList(),
    val currentIndex: Int = 0,
    val phase: StoryPhase = StoryPhase.WRITING,
    val error: String? = null,
    val narration: NarrationState = NarrationState.IDLE,
    val narratingSceneId: String? = null,
    val narrationError: String? = null,
    val voiceNote: String? = null
) {
    val currentScene: StoryScene? get() = scenes.getOrNull(currentIndex)
}

/** Everything the scene cards can ask the ViewModel to do. */
sealed class VisualAction {
    data object NextScene : VisualAction()
    data object PreviousScene : VisualAction()
    data object PlayScene : VisualAction()
    data object PauseNarration : VisualAction()
    data object ResumeNarration : VisualAction()
    data object ReplayScene : VisualAction()
    data object StopNarration : VisualAction()
    data object RestartStory : VisualAction()
    data object StopStory : VisualAction()
    data class RetryImage(val sceneId: String) : VisualAction()
}

/**
 * Parses the AI's scene script. The model is asked for a plain labelled format rather than JSON,
 * so no extra JSON dependency is needed and partial output still yields usable scenes.
 */
object SceneScriptParser {
    const val MAX_SCENES = 8
    const val DEFAULT_STYLE = "Cinematic, consistent lighting and colour palette, realistic detail"

    private val sceneHeader = Regex("^SCENE\\s*\\d+\\b.*$", RegexOption.IGNORE_CASE)
    private val fieldLine = Regex("^([A-Z]+):\\s*(.*)$")
    private val topicPrefix = Regex(
        "^(?:jarvis[, ]+)?(?:visual story|visual explanation)" +
            "(?:\\s+(?:banao|bana do|about|on|for|ke baare mein|ke bare mein|ki|ka|ke))?" +
            "\\s*[:,-]?\\s*(.+)$",
        RegexOption.IGNORE_CASE
    )

    data class Draft(
        val kind: SceneKind,
        val title: String,
        val explanation: String,
        val narrative: String,
        val image: String
    )

    data class Script(val style: String, val scenes: List<Draft>)

    /** Returns the topic if the message asks for a visual story, otherwise null. */
    fun topicFrom(command: String): String? =
        topicPrefix.find(command.trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    fun buildPrompt(topic: String): String = buildString {
        appendLine("Create a visual explanation or story about: $topic")
        appendLine("Choose between 3 and $MAX_SCENES scenes, based on how much the topic needs.")
        appendLine("Keep the sequence logical. Each scene must follow from the one before it.")
        appendLine("Label each scene KIND as fact (established science or history), fiction (invented story), or hypothetical (a simulation of what might happen). Never present fiction or hypotheticals as verified fact.")
        appendLine("Use exactly this format and nothing else:")
        appendLine("STYLE: one line describing the visual style, reused for every scene")
        appendLine("SCENE 1")
        appendLine("KIND: fact | fiction | hypothetical")
        appendLine("TITLE: short scene title")
        appendLine("EXPLANATION: 2 to 3 sentences explaining the scene")
        appendLine("NARRATION: 2 to 4 spoken sentences in natural, everyday Pakistani Roman Urdu (Latin script, not Urdu script). Keep the facts of the EXPLANATION. Do not read the English text word for word.")
        appendLine("IMAGE: one original image description. Name recurring characters and places the same way in every scene. No text, logos or watermarks.")
        appendLine("Repeat the SCENE block for each scene.")
    }

    fun parse(reply: String): Script {
        var style = ""
        val blocks = mutableListOf<MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        reply.lines()
            .map { it.replace("*", "").replace("`", "").trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                if (sceneHeader.matches(line)) {
                    current = mutableMapOf<String, String>().also { blocks.add(it) }
                    return@forEach
                }
                val match = fieldLine.matchEntire(line) ?: return@forEach
                val key = match.groupValues[1]
                val value = match.groupValues[2].trim()
                if (key == "STYLE") {
                    if (style.isEmpty()) style = value
                } else {
                    current?.putIfAbsent(key, value)
                }
            }
        val drafts = blocks.mapNotNull { fields ->
            val title = fields["TITLE"].orEmpty()
            val narration = fields["NARRATION"].orEmpty()
            val image = fields["IMAGE"].orEmpty()
            // A scene without a title, narration or image cannot be shown or narrated, so it is skipped.
            if (title.isBlank() || narration.isBlank() || image.isBlank()) {
                null
            } else {
                Draft(
                    kind = SceneKind.parse(fields["KIND"]),
                    title = title,
                    explanation = fields["EXPLANATION"].orEmpty(),
                    narrative = narration,
                    image = image
                )
            }
        }.take(MAX_SCENES)
        return Script(style = style.ifBlank { DEFAULT_STYLE }, scenes = drafts)
    }

    /** The full prompt sent to the image API. The shared style keeps the scenes visually consistent. */
    fun imagePromptFor(scene: StoryScene, style: String): String =
        "$style. ${scene.imagePrompt}. Original artwork. No text, no logos, no watermarks."
}
