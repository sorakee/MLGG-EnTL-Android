package ggxen.patcher

/** The apps the patch supports. The patched copy is installed beside the official one under its own
 *  package name, so the store keeps updating the official app and the patcher follows it. */
enum class Game(val official: String, val title: String, val store: String, val isX: Boolean) {
    X("jp.co.fanzagames.muvluv_ggx_app", "Muv-Luv Girls Garden X", "DMM GAMES STORE", true),
    ALL_AGES("com.dmm.dmmgames.muvluv_gg_app", "Muv-Luv Girls Garden", "DMM GAMES STORE", false),

    /** Google Play's all-ages release. Same game build as ALL_AGES, but shipped as an app bundle (a base APK
     *  plus a native-library split) and wrapped by Google Play's integrity protection (PairIP). */
    PLAY("com.dmm.games.muvluvgg", "Muv-Luv Girls Garden (Google Play)", "Google Play", false);

    val patched get() = "$official.en"
    /** Launcher name of the English copy. The Play copy gets its own, so it can't be mistaken for the DMM
     *  all-ages copy when both are installed. */
    val patchedLabel get() = if (this == PLAY) "Muv-Luv Girls Garden (Play EN)" else "$title (EN)"
}

/** Choices baked into the patched app (libggxen-settings.so); the agent reads them as its settings. */
data class Options(
    val includeR18: Boolean = true,
    val demosaic: Boolean = false,
    val uninterruptedVoice: Boolean = false,
    val shareScenes: Boolean = true,
    val sendUntranslatedUi: Boolean = true,
    val fitUiLabels: Boolean = true,
    val updatePatch: Boolean = true,
) {
    fun toJson(game: Game): String {
        val r18 = includeR18 && game.isX
        val demo = demosaic && game.isX
        return """{"Text":{"FitUiLabels":$fitUiLabels},"Report":{"LogUntranslatedUi":true,"ShareScenes":$shareScenes,""" +
            """"SendUntranslatedUi":$sendUntranslatedUi},"Update":{"IncludeR18":$r18,"UpdatePatch":$updatePatch},""" +
            """"QoL":{"Demosaic":$demo,"UninterruptedVoice":$uninterruptedVoice}}"""
    }
}
