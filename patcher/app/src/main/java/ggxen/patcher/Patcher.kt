package ggxen.patcher

import android.content.Context
import com.reandroid.apk.ApkModule
import com.reandroid.archive.ByteInputSource
import com.reandroid.archive.FileInputSource
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock
import com.reandroid.arsc.chunk.xml.ResXmlAttribute
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Builds the patched copy from the official app's installed APKs (any app may read another app's APKs):
 *  - package renamed to <official>.en, provider authorities with it, label "<title> (EN)"; the DMM login
 *    callback scheme stays as it is (tested: login works);
 *  - lib/arm64-v8a: libmain.so swapped for one that also loads libggxen.so (prebuilt per Unity version, keyed by
 *    the original's SHA-256), plus libggxen.so (Frida Gadget), its config, the loader, the agent and the baked
 *    settings;
 *  - old signatures dropped, then every APK signed with this player's key (Signer).
 *
 * Google Play ships the Play version as an app bundle: a base APK plus a config.arm64_v8a split that holds the
 * native libraries. Both are patched, renamed and signed together, and installed as one session. The Play base
 * also carries Google Play's integrity protection (PairIP), whose Application wrapper runs a license check
 * before the game starts; the copy is re-signed and installed by this patcher, so that check can only fail and
 * is removed (see [patch]).
 */
class Patcher(private val context: Context, private val signer: Signer) {

    class PatchError(message: String) : Exception(message)

    private class ApkInput(val file: File, val isBase: Boolean)

    fun patch(game: Game, options: Options, progress: (String) -> Unit): List<File> {
        val info = try {
            context.packageManager.getApplicationInfo(game.official, 0)
        } catch (e: Exception) {
            throw PatchError("${game.title} isn't installed. Install it from ${game.store} first.")
        }
        val nativeDir = info.nativeLibraryDir
        if (nativeDir != null && File(nativeDir, "libggxen.so").exists())
            throw PatchError("The installed ${game.title} is already a patched copy. Uninstall it and install the official app from ${game.store}.")
        val base = File(info.sourceDir)
        val splits = info.splitSourceDirs.orEmpty().map(::File)
        val inputs = listOf(ApkInput(base, true)) + splits.map { ApkInput(it, false) }

        val work = File(context.cacheDir, "work").apply { deleteRecursively(); mkdirs() }
        val unsignedFiles = mutableListOf<File>()
        var sawLibmain = false
        try {
            for (input in inputs) {
                progress(if (input.isBase) "Reading the official app…" else "Reading ${input.file.name}…")
                val module = ApkModule.loadApkFile(input.file)
                try {
                    if (module.containsFile(LIB + "libggxen.so"))
                        throw PatchError("The installed ${game.title} is already a patched copy. Uninstall it and install the official app from ${game.store}.")
                    val manifest = module.androidManifest
                    val old = manifest.packageName
                    if (old != game.official) throw PatchError("Unexpected package name $old in ${input.file.name}.")
                    if (module.inputSources.any { it.name.endsWith("/libpairipcore.so") })
                        throw unsupportedPairIp(game, "native code protection")

                    progress("Renaming the package…")
                    // Manifest AND resource table: Unity looks up its own strings with getIdentifier(name, "string",
                    // getPackageName()), which finds nothing (and crashes the game) if the table keeps the old name.
                    module.setPackageName(game.patched)
                    if (module.hasTableBlock()) for (pkg in module.tableBlock.listPackages()) if (pkg.name == old) pkg.name = game.patched
                    if (manifest.packageName != game.patched) manifest.packageName = game.patched
                    val attrs = manifest.manifestElement.recursiveAttributes()
                    while (attrs.hasNext()) {
                        val a = attrs.next() as ResXmlAttribute
                        if (a.name != "authorities") continue
                        val value = a.valueAsString ?: continue
                        val renamed = value.split(';').joinToString(";") { if (it.startsWith("$old.")) game.patched + it.substring(old.length) else it }
                        if (renamed != value) a.setValueAsString(renamed)
                    }

                    if (input.isBase) {
                        manifest.setApplicationLabel(game.patchedLabel)
                        // Google Play's integrity protection (PairIP) is an Application subclass that runs its
                        // license check in attachBaseContext, before the game or any hook can start. It checks
                        // the Play install and signature, which a re-signed copy made by this patcher can never
                        // satisfy, so the official wrapper is replaced with the plain Application. The game does
                        // not use an Application subclass of its own (the DMM builds have none).
                        val applicationClass = manifest.applicationClassName
                        if (applicationClass != null && applicationClass.startsWith("com.pairip.")) {
                            checkPairIpIsLicenseOnly(game, module, manifest)
                            manifest.applicationClassName = "android.app.Application"
                        }
                    }
                    module.refreshManifest()

                    val libmain = module.getInputSource(LIB + "libmain.so")
                    if (libmain != null) {
                        sawLibmain = true
                        progress("Adding the patch…")
                        val sha = libmain.openStream().use { sha256(it) }
                        val patchedLibmain = try {
                            context.assets.open("libmain/$sha.so").use { it.readBytes() }
                        } catch (e: Exception) {
                            throw PatchError("This game version uses an engine build the patcher doesn't know yet (libmain $sha). Update the patcher.")
                        }
                        replace(module, ByteInputSource(patchedLibmain, LIB + "libmain.so"), libmain)
                        val gadget = File(work, "libggxen.so")
                        context.assets.open("libggxen.so").use { input -> gadget.outputStream().use { input.copyTo(it) } }
                        replace(module, FileInputSource(gadget, LIB + "libggxen.so"), libmain)
                        replace(module, ByteInputSource(CONFIG.toByteArray(), LIB + "libggxen.config.so"), libmain)
                        replace(module, ByteInputSource(context.assets.open("loader.js").use { it.readBytes() }, LIB + "libggxen-loader.so"), libmain)
                        replace(module, ByteInputSource(context.assets.open("agent.js").use { it.readBytes() }, LIB + "libggxen-agent.so"), libmain)
                        replace(module, ByteInputSource(options.toJson(game).toByteArray(), LIB + "libggxen-settings.so"), libmain)
                    }

                    // The official v1 signature files and v2/v3 block don't fit the changed APK. Play's split
                    // APKs also carry a stamp naming the certificate they were built with; it is stale once the
                    // copy is signed with the player's key.
                    module.zipEntryMap.removeIf { src ->
                        val n = src.name
                        n == "stamp-cert-sha256" ||
                            (n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".EC") ||
                                n.endsWith(".DSA") || n == "META-INF/MANIFEST.MF"))
                    }
                    module.apkSignatureBlock = null

                    progress("Writing the patched app…")
                    val unsigned = File(work, "unsigned-${input.file.name}")
                    module.writeApk(unsigned)
                    unsignedFiles += unsigned
                } finally {
                    module.close()
                }
            }
            if (!sawLibmain) throw PatchError("libmain.so not found in the installed ${game.title}.")
        } catch (e: Exception) {
            File(work, "libggxen.so").delete()
            throw e
        }

        progress("Signing with your key…")
        val signedFiles = unsignedFiles.map { unsigned ->
            val signed = File(unsigned.parentFile, "signed-${unsigned.name.removePrefix("unsigned-")}")
            signer.sign(unsigned, signed)
            unsigned.delete()
            signed
        }
        File(work, "libggxen.so").delete()
        return signedFiles
    }

    /**
     * Removing the PairIP Application is only safe while PairIP is nothing but the license check (as in Play
     * 1.0.75): its wrapper extends android.app.Application directly, and no game code depends on it. PairIP can
     * also move game methods into its own virtual machine (VMRunner, libpairipcore.so) or start the check from a
     * component of its own; such a copy would crash or still show "Get this app from Google Play", so stop with a
     * clear message instead of installing it.
     */
    private fun checkPairIpIsLicenseOnly(game: Game, module: ApkModule, manifest: AndroidManifestBlock) {
        val attrs = manifest.manifestElement.recursiveAttributes()
        while (attrs.hasNext()) {
            val a = attrs.next() as ResXmlAttribute
            if (a.name != "name" || a.valueAsString?.startsWith("com.pairip.") != true) continue
            val tag = a.parentElement?.name
            if (tag == "provider" || tag == "receiver" || tag == "service")
                throw unsupportedPairIp(game, "a license $tag")
        }
        val vmRunner = "Lcom/pairip/VMRunner;".toByteArray()
        for (dex in module.listDexFiles())
            if (dex.openStream().use { contains(it, vmRunner) }) throw unsupportedPairIp(game, "code protection")
    }

    private fun unsupportedPairIp(game: Game, what: String) = PatchError(
        "This ${game.title} version adds Google Play $what that the patcher can't remove yet. Wait for a patcher update.")

    /** Whether the stream holds the byte sequence (read in blocks; a match may span two blocks). */
    private fun contains(input: InputStream, pattern: ByteArray): Boolean {
        val buf = ByteArray((1 shl 16) + pattern.size)
        var kept = 0
        while (true) {
            val n = input.read(buf, kept, buf.size - kept)
            if (n < 0) return false
            val end = kept + n
            outer@ for (i in 0..end - pattern.size) {
                for (j in pattern.indices) if (buf[i + j] != pattern[j]) continue@outer
                return true
            }
            kept = minOf(pattern.size - 1, end)
            System.arraycopy(buf, end - kept, buf, 0, kept)
        }
    }

    /** Adds (or replaces) an entry, with the compression of a reference entry (native libraries). */
    private fun replace(module: ApkModule, source: com.reandroid.archive.InputSource, like: com.reandroid.archive.InputSource) {
        source.method = like.method
        module.zipEntryMap.remove(source.name)
        module.add(source)
    }

    companion object {
        const val LIB = "lib/arm64-v8a/"
        /** Gadget config: run the loader next to it (no listening port), V8 engine. The loader starts the
         *  built-in agent (libggxen-agent.so) or a newer signed one the agent downloaded. */
        const val CONFIG = """{"interaction":{"type":"script","path":"./libggxen-loader.so","on_change":"ignore"},"runtime":"v8","teardown":"minimal"}"""

        fun sha256(input: InputStream): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
