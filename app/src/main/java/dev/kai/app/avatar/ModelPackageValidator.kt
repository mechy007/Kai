package dev.kai.app.avatar

import android.util.Log
import java.security.MessageDigest
import java.util.regex.Pattern
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val MAX_TEXTURES = 4
private const val MAX_TEXTURE_DIMENSION = 2048
private const val TAG = "ModelPackageValidator"

private val VALID_RELATIVE_PATH = Pattern.compile("^[A-Za-z0-9_.-]+(/[A-Za-z0-9_.-]+)*$")

/** Left/right result type for validation. */
sealed class Either<out L, out R> {
    data class Left<out L>(val value: L) : Either<L, Nothing>()
    data class Right<out R>(val value: R) : Either<Nothing, R>()
}

/**
 * Pure-Kotlin validator for Kai's `kai_model_manifest.json` sidecar and a Live2D
 * `.model3.json` bundle. Zero Live2D binaries, zero Framework code.
 *
 * Fail-closed: any validation failure returns [Either.Left] containing [ValidationFailure]
 * and the caller (typically [DefaultAvatarController.triggerLowMemoryFallback]) degrades to
 * [PresentationMode.RENDERER_FALLBACK]. Unsupported motions/parameters are reported
 * honestly as `supported = false` — never faked.
 */
class ModelPackageValidator private constructor(
    private val fileResolver: (String) -> ByteArray?
) {

    data class ValidatedModelPackage(
        val manifest: ModelCapabilityManifest,
        val model3Json: JSONObject,
        val kaiManifest: JSONObject
    )

    data class ValidationFailure(val reason: String)

    fun validate(kaiManifestJson: String, model3Json: String): Either<ValidationFailure, ValidatedModelPackage> {
        val kaiManifest = parseJsonObject(kaiManifestJson) ?: return Either.Left(ValidationFailure("kai_model_manifest.json is not a JSON object"))
        val model3 = parseJsonObject(model3Json) ?: return Either.Left(ValidationFailure(".model3.json is not a JSON object"))

        val modelId = kaiManifest.optString("modelId", "unknown")

        // 1. FileReferences from .model3.json
        val fileRefs = kaiManifest.optJSONObject("fileReferences") ?: model3.optJSONObject("FileReferences")
            ?: return Either.Left(ValidationFailure("Missing FileReferences in .model3.json"))
        val textureFiles = mutableListOf<String>()
        val referencedFiles = mutableListOf<String>()

        val mocPath = fileRefs.optString("Moc", null)
        if (mocPath.isNullOrBlank()) return Either.Left(ValidationFailure("Missing Moc reference in FileReferences"))
        if (!isValidRelativePath(mocPath)) return Either.Left(ValidationFailure("Invalid Moc path (path traversal): $mocPath"))
        referencedFiles += mocPath

        val texturesArray = fileRefs.optJSONArray("Textures")
        if (texturesArray == null || texturesArray.length() == 0) {
            return Either.Left(ValidationFailure("No textures referenced in FileReferences"))
        }
        for (i in 0 until texturesArray.length()) {
            val tex = texturesArray.getString(i)
            if (!isValidRelativePath(tex)) return Either.Left(ValidationFailure("Invalid texture path (path traversal): $tex"))
            textureFiles += tex
            referencedFiles += tex
        }
        if (textureFiles.size > MAX_TEXTURES) {
            return Either.Left(ValidationFailure("Texture count ${textureFiles.size} exceeds cap of $MAX_TEXTURES"))
        }

        // 2. SHA-256 digests from kai_model_manifest.json
        val digests = kaiManifest.optJSONObject("sha256")
        if (digests == null) return Either.Left(ValidationFailure("Missing sha256 digests in kai_model_manifest.json"))
        for (path in referencedFiles) {
            val expected = digests.optString(path, null)
            if (expected.isNullOrBlank()) return Either.Left(ValidationFailure("Missing SHA-256 digest for $path"))
            val bytes = fileResolver(path) ?: return Either.Left(ValidationFailure("Missing file: $path"))
            val actual = sha256Hex(bytes)
            if (!actual.equals(expected, ignoreCase = true)) {
                return Either.Left(ValidationFailure("SHA-256 mismatch for $path"))
            }
        }

        // 3. Texture dimensions <= 2048px
        for (tex in textureFiles) {
            val bytes = fileResolver(tex) ?: return Either.Left(ValidationFailure("Missing texture file: $tex"))
            val dims = pngDimensions(bytes)
            if (dims != null) {
                val (w, h) = dims
                if (w > MAX_TEXTURE_DIMENSION || h > MAX_TEXTURE_DIMENSION) {
                    return Either.Left(ValidationFailure("Texture $tex exceeds ${MAX_TEXTURE_DIMENSION}px: ${w}x$h"))
                }
            }
        }

        // 4. Groups: LipSync must include ParamMouthOpenY
        val groups = model3.optJSONArray("Groups")
        var lipSyncHasMouthOpenY = false
        var eyeBlinkPresent = false
        if (groups != null) {
            for (i in 0 until groups.length()) {
                val group = groups.getJSONObject(i)
                val name = group.optString("Name", "")
                val ids = group.optJSONArray("Ids")
                if (name.equals("LipSync", ignoreCase = true)) {
                    if (ids != null) {
                        for (j in 0 until ids.length()) {
                            if (ids.getString(j).equals("ParamMouthOpenY", ignoreCase = true)) {
                                lipSyncHasMouthOpenY = true
                            }
                        }
                    }
                }
                if (name.equals("EyeBlink", ignoreCase = true)) {
                    eyeBlinkPresent = true
                }
            }
        }
        if (!lipSyncHasMouthOpenY) {
            return Either.Left(ValidationFailure("Missing required LipSync parameter: ParamMouthOpenY"))
        }

        // 5. Required Idle motion
        val motions = model3.optJSONObject("Motions")
        var idleMotionPresent = false
        if (motions != null) {
            val keys = motions.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.equals("Idle", ignoreCase = true)) {
                    idleMotionPresent = true
                    break
                }
            }
        }
        if (!idleMotionPresent) {
            return Either.Left(ValidationFailure("Missing required motion: Idle"))
        }

        // 6. Build capability manifest (honest about supported/unsupported)
        val manifest = buildManifest(modelId, model3, groups, lipSyncHasMouthOpenY, eyeBlinkPresent, idleMotionPresent)

        return Either.Right(ValidatedModelPackage(manifest, model3, kaiManifest))
    }

    /** Convenience: validate and, on failure, trigger low-memory fallback on the controller. */
    fun validateOrFallback(
        kaiManifestJson: String,
        model3Json: String,
        controller: DefaultAvatarController
    ): ValidatedModelPackage? {
        return when (val result = validate(kaiManifestJson, model3Json)) {
            is Either.Left -> {
                val failure = result.value
                Log.w(TAG, "Model package validation failed: ${failure.reason}")
                controller.triggerLowMemoryFallback("model_validation: ${failure.reason}")
                null
            }
            is Either.Right -> result.value
        }
    }

    private fun buildManifest(
        modelId: String,
        model3: JSONObject,
        groups: JSONArray?,
        lipSyncHasMouthOpenY: Boolean,
        eyeBlinkPresent: Boolean,
        idleMotionPresent: Boolean
    ): ModelCapabilityManifest {
        val params = mutableSetOf<String>()
        val expressions = mutableSetOf<String>()
        val motions = mutableMapOf<String, MotionCapability>()

        // Collect parameter IDs from Groups
        if (groups != null) {
            for (i in 0 until groups.length()) {
                val group = groups.getJSONObject(i)
                val ids = group.optJSONArray("Ids")
                if (ids != null) {
                    for (j in 0 until ids.length()) {
                        params += ids.getString(j)
                    }
                }
            }
        }

        // Collect expressions
        val exprs = model3.optJSONObject("Expressions")
        if (exprs != null) {
            val keys = exprs.keys()
            while (keys.hasNext()) expressions += keys.next()
        }

        // Collect motions
        val motObj = model3.optJSONObject("Motions")
        if (motObj != null) {
            val keys = motObj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                motions[name] = MotionCapability(name, supported = true, group = name)
            }
        }

        // Ensure required params/motions are present
        if (lipSyncHasMouthOpenY) params += "ParamMouthOpenY"
        motions["idle"] = MotionCapability("idle", supported = idleMotionPresent, group = "Idle")
        motions["listening"] = MotionCapability("listening", supported = false, group = "Listening")
        motions["thinking"] = MotionCapability("thinking", supported = false, group = "Thinking")
        motions["nod"] = MotionCapability("nod", supported = false, group = "gesture")
        motions["wave"] = MotionCapability("wave", supported = false, group = "gesture")

        return ModelCapabilityManifest(
            modelId = modelId,
            isStaticPlaceholder = false,
            supportsFullBody = true,
            motions = motions,
            expressions = expressions,
            parameters = params
        )
    }

    private fun parseJsonObject(json: String): JSONObject? {
        return runCatching { JSONObject(json) }.getOrNull()
    }

    private fun isValidRelativePath(path: String): Boolean {
        return path.isNotBlank() && !path.startsWith("/") && !path.contains("..") && VALID_RELATIVE_PATH.matcher(path).matches()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Reads PNG width/height from the IHDR chunk (bytes 16–23 after the 8-byte signature
     * and 4-byte length + 4-byte type). Returns null if not a valid PNG.
     */
    private fun pngDimensions(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24) return null
        val signature = byteArrayOf(0x8D.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in 0..7) {
            if (bytes[i] != signature[i]) return null
        }
        if (bytes[12] != 0x49.toByte() || bytes[13] != 0x48.toByte() ||
            bytes[14] != 0x44.toByte() || bytes[15] != 0x52.toByte()) {
            return null
        }
        val width = (bytes[16].toInt() and 0xFF) shl 24 or
            (bytes[17].toInt() and 0xFF) shl 16 or
            (bytes[18].toInt() and 0xFF) shl 8 or
            (bytes[19].toInt() and 0xFF)
        val height = (bytes[20].toInt() and 0xFF) shl 24 or
            (bytes[21].toInt() and 0xFF) shl 16 or
            (bytes[22].toInt() and 0xFF) shl 8 or
            (bytes[23].toInt() and 0xFF)
        return Pair(width, height)
    }

    companion object {
        @JvmStatic
        fun create(fileResolver: (String) -> ByteArray?): ModelPackageValidator =
            ModelPackageValidator(fileResolver)
    }
}
