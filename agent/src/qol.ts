// Ports of Demosaic.cs and UninterruptedVoice.cs ([QoL], both off by default). Purely client-side.
import { cls, every } from "./game.js";
import * as log from "./log.js";

const NEUTRAL_KEYWORD = "GGX_ENPATCH_NO_MOSAIC";

/** The mosaic is a URP renderer feature that only pixelates while its shader keyword is on: point the
 *  keyword at a name no shader uses.
 *
 *  Two rules learned the hard way (an X copy crashed at every start, 0.2.2):
 *  - No Unity API calls while the agent starts: that runs as il2cpp initializes, before Unity's object system
 *    is up, and Resources.FindObjectsOfTypeAll faulted there and left the engine to crash a moment later. The
 *    catch-up for a renderer asset created before the hook runs once, on the first frame.
 *  - Set the keyword through the game's own setter: the bridge writes a string field as a bare pointer, with no
 *    GC write barrier, so the incremental GC could free the new string while the mosaic pass still reads it. */
export function demosaic(): void {
    const feature = cls("Assembly-CSharp", "Assets.CustomRendererFeatures.MosaicRendererFeature");
    const neutralize = (f: Il2Cpp.Object) => {
        const settings = f.tryField<Il2Cpp.Object>("passSettings")?.value;
        if (!settings || settings.isNull()) return;
        const current = settings.method<Il2Cpp.String>("get_Keyword").invoke();
        const keyword = current.isNull() ? null : current.content;
        if (keyword === NEUTRAL_KEYWORD) return;
        const setter = settings.tryMethod("set_Keyword", 1);
        if (!setter) {
            log.warn("Demosaic: this game version has no Keyword setter; the mosaic stays on.");
            return;
        }
        setter.invoke(Il2Cpp.string(NEUTRAL_KEYWORD));
        log.info(`Demosaic: mosaic keyword "${keyword}" turned off.`);
    };
    feature.method("Create").implementation = function (this: any) {
        this.method("Create").invoke();
        try {
            neutralize(this);
        } catch (e) {
            log.errorOf("demosaic", e);
        }
    };
    let caughtUp = false;
    every(1, "demosaic", () => {
        if (caughtUp) return;
        caughtUp = true;
        const all = cls("UnityEngine.CoreModule", "UnityEngine.Resources")
            .method<Il2Cpp.Array<Il2Cpp.Object>>("FindObjectsOfTypeAll", 1).overload("System.Type").invoke(feature.type.object);
        for (let i = 0; i < all.length; i++) neutralize(all.get(i));
    });
}

/** Advancing a story line calls AudioManager.StopVoice, which cuts the voice off: skip it while a scenario
 *  is open (the next voice gets its own source). Leaving the scenario stops voices as usual. Only void
 *  methods are hooked: UniTask-returning ones can't be intercepted safely. */
export function uninterruptedVoice(): void {
    let inScenario = false;
    const controller = cls("GameUi", "Assets.GameUi.Scenario.ScenarioController");
    const refresh = controller.methods.find(m => m.name === "Refresh" && m.parameterCount === 0 && m.returnType.name === "System.Void");
    if (refresh) refresh.implementation = function (this: any) {
        this.method("Refresh", 0).invoke();
        inScenario = true;
    };
    controller.method("StartPlayVoices").implementation = function (this: any, ...args: any[]) {
        const r = this.method("StartPlayVoices").invoke(...args);
        inScenario = true;
        return r;
    };
    cls("GameUi", "Assets.GameUi.Scenario.ScenarioComponent").method("OnDisable").implementation = function (this: any) {
        this.method("OnDisable").invoke();
        if (!inScenario) return;
        inScenario = false;
        try {
            const audio = this.method("get_AudioManager").invoke() as Il2Cpp.Object;
            if (!audio.isNull()) audio.method("StopVoice").invoke();  // its own StopVoice may have been skipped
        } catch (e) {
            log.errorOf("voice", e);
        }
    };
    cls("Externals", "Assets.GameUi.Externals.AudioManager").method("StopVoice").implementation = function (this: any, ...args: any[]) {
        if (inScenario) return;
        return this.method("StopVoice").invoke(...args);
    };
    log.info("UninterruptedVoice on.");
}
