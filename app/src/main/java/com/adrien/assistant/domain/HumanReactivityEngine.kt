package com.adrien.assistant.domain

import com.adrien.assistant.data.experience.HumanReactivitySettings

data class HumanSignalAnalysis(
    val cleanedInput: String,
    val hadStutter: Boolean,
    val hadHesitations: Boolean,
    val detectedFatigueOrPressure: Boolean,
    val guardrailsApplied: List<String>,
)

data class HumanReply(
    val text: String,
    val analysis: HumanSignalAnalysis,
    val delayMs: Long,
)

/**
 * Moteur local déterministe de réactivité humaine & présence (100 % hors ligne).
 * Tolère les bégaiements, hésitations et signes de fatigue/soupirs,
 * applique des garde-fous locaux stricts et reste interrompable instantanément.
 */
object HumanReactivityEngine {

    private val STUTTER_REGEX = Regex("\\b([a-zA-ZÀ-ÿ]{1,3})(?:-\\1)+([a-zA-ZÀ-ÿ]*)\\b", RegexOption.IGNORE_CASE)
    private val REPEATED_WORD_REGEX = Regex("\\b([a-zA-ZÀ-ÿ]{1,12})\\s+\\1\\b", RegexOption.IGNORE_CASE)
    private val HESITATION_REGEX = Regex(
        "\\b(euh+|euu+h*|hmm+|hmmm+|hm|ben+|bah+|enfin bon|du coup|genre|comment dire)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val FATIGUE_KEYWORDS = listOf(
        "soupir", "pfff", "pff", "fatigu", "crev", "épuis", "epuis",
        "j'en peux plus", "marre", "trop", "stress", "pressé", "presse",
        "vite", "panique", "débord", "debord", "mal à la tête", "ras le bol",
    )
    private val FALSE_ACTION_VERBS = listOf(
        "j'ai envoyé", "j'ai supprimé", "j'ai appelé", "j'ai payé",
    )

    fun analyzeAndRespond(
        rawInput: String,
        settings: HumanReactivitySettings,
    ): HumanReply {
        val trimmed = rawInput.trim().take(400)
        val guardrails = mutableListOf<String>()

        if (trimmed.isEmpty()) {
            return HumanReply(
                text = "Prends ton temps. Dis-moi juste un mot quand tu veux.",
                analysis = HumanSignalAnalysis("", false, false, false, listOf("Entrée vide gérée")),
                delayMs = 120L,
            )
        }

        var working = trimmed
        var hadStutter = false
        var hadHesitations = false

        if (settings.tolerateStutterAndHesitations) {
            val afterStutter = STUTTER_REGEX.replace(working) { match ->
                hadStutter = true
                match.groupValues[1] + match.groupValues[2]
            }
            val afterRepeated = REPEATED_WORD_REGEX.replace(afterStutter) { match ->
                hadStutter = true
                match.groupValues[1]
            }
            val afterHesitations = HESITATION_REGEX.replace(afterRepeated) {
                hadHesitations = true
                " "
            }
            working = afterHesitations.replace(Regex("\\s{2,}"), " ")
                .replace(Regex("[,.;]+\\s*([,.;]+)"), "$1")
                .trim()
        }

        val lower = trimmed.lowercase()
        val fatigueDetected = FATIGUE_KEYWORDS.any { lower.contains(it) } ||
            trimmed.contains("...") && trimmed.length < 40

        if (hadStutter) guardrails.add("Bégaiement lissé sans jugement")
        if (hadHesitations) guardrails.add("Hésitations filtrées")
        if (fatigueDetected && settings.fatigueShortReplies) {
            guardrails.add("Réponse raccourcie (fatigue / pression)")
        }

        val coreTopic = working.ifBlank { "ce qui te pèse" }.take(64)
        val level = settings.humanityLevel.coerceIn(0f, 1f)

        val candidate = when {
            fatigueDetected && settings.fatigueShortReplies -> when {
                level < 0.35f -> "Noté. Une seule étape à la fois : $coreTopic ?"
                level <= 0.7f -> "Respire, c’est ok. On va droit au but sur « $coreTopic » ?"
                else -> "Souffle un coup, pas de pression. On garde juste l’essentiel : « $coreTopic » ?"
            }
            lower.contains("rappel") -> when {
                level < 0.35f -> "Ouvre Rappels pour le programmer en local."
                level <= 0.7f -> "Je note l’idée : passe par l’onglet Rappels pour le caler (15 min / 1 h)."
                else -> "Bien reçu, j’entends que c’est important. Tu peux le caler tranquillement dans Rappels."
            }
            lower.contains("bug") || lower.contains("erreur") -> when {
                level < 0.35f -> "Consigne-le dans Labo → Mémoire pour ne pas le revoir."
                level <= 0.7f -> "Bien vu. Enregistre-le dans Labo → Mémoire : Adrien comptera les occurrences."
                else -> "Merci de l’avoir repéré. Note-le dans Labo → Mémoire, on garde la trace ensemble."
            }
            hadStutter || hadHesitations -> when {
                level < 0.35f -> "Compris : « $coreTopic ». Quelle suite ?"
                level <= 0.7f -> "Pas de souci, j’ai saisi : « $coreTopic ». Tu veux qu’on note ça ?"
                else -> "Prends tout ton temps, j’ai bien compris « $coreTopic ». On y va à ton rythme."
            }
            else -> when {
                level < 0.35f -> "Reçu : « $coreTopic »."
                level <= 0.7f -> "Compris : « $coreTopic ». En local, je peux créer une tâche, un rappel ou une note."
                else -> "Bien reçu pour « $coreTopic ». Je suis là : tâche, rappel ou note mémoire, c’est comme tu veux."
            }
        }

        // Garde-fous locaux stricts : concision + aucune promesse d'action externe non exécutée
        var safeText = candidate
        if (settings.strictLocalGuardrails) {
            if (FALSE_ACTION_VERBS.any { safeText.lowercase().contains(it) }) {
                safeText = "Noté en local uniquement. Aucune action externe n’a été lancée."
                guardrails.add("Blocage fausse promesse externe")
            }
            val maxChars = if (fatigueDetected && settings.fatigueShortReplies) 96 else 160
            if (safeText.length > maxChars) {
                safeText = safeText.take(maxChars - 1).trimEnd() + "…"
                guardrails.add("Longueur plafonnée ($maxChars car.)")
            }
            if (settings.allowImmediateInterrupt) {
                guardrails.add("Interruption directe active")
            }
        }

        val delayMs = when {
            fatigueDetected && settings.fatigueShortReplies -> 180L
            level < 0.35f -> 160L
            level <= 0.7f -> 260L
            else -> 320L
        }

        return HumanReply(
            text = safeText,
            analysis = HumanSignalAnalysis(
                cleanedInput = working.ifBlank { trimmed },
                hadStutter = hadStutter,
                hadHesitations = hadHesitations,
                detectedFatigueOrPressure = fatigueDetected,
                guardrailsApplied = guardrails,
            ),
            delayMs = delayMs,
        )
    }
}
