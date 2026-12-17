package dev.kai.app.avatar

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelPackageValidatorTest {

    private val textureBytes = validPngBytes(64, 64)
    private val validKaiManifest = """
        {
          "modelId": "test-character",
          "sha256": {
            "model.moc3": "${sha256HexBytes("moc-bytes".toByteArray())}",
            "textures/texture_00.png": "${sha256HexBytes(textureBytes)}",
            "motions/idle.motion3.json": "${sha256HexBytes("idle-motion".toByteArray())}"
          }
        }
    """.trimIndent()

    private val validModel3Json = """
        {
          "FileReferences": {
            "Moc": "model.moc3",
            "Textures": ["textures/texture_00.png"]
          },
          "Groups": [
            {"Name": "LipSync", "Ids": ["ParamMouthOpenY"]},
            {"Name": "EyeBlink", "Ids": ["ParamEyeLOpen", "ParamEyeROpen"]}
          ],
          "Motions": {
            "Idle": [{"File": "motions/idle.motion3.json"}]
          }
        }
    """.trimIndent()

    private val files = mapOf(
        "model.moc3" to "moc-bytes".toByteArray(),
        "textures/texture_00.png" to validPngBytes(64, 64),
        "motions/idle.motion3.json" to "idle-motion".toByteArray()
    )

    private fun sha256Hex(input: String): String = sha256HexBytes(input.toByteArray())

    private fun sha256HexBytes(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun validPngBytes(width: Int, height: Int): ByteArray {
        val bytes = ByteArray(24)
        val sig = byteArrayOf(0x8D.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        System.arraycopy(sig, 0, bytes, 0, 8)
        bytes[8] = 0; bytes[9] = 0; bytes[10] = 0; bytes[11] = 13
        bytes[12] = 0x49.toByte(); bytes[13] = 0x48.toByte(); bytes[14] = 0x44.toByte(); bytes[15] = 0x52.toByte()
        bytes[16] = (width shr 24).toByte(); bytes[17] = (width shr 16).toByte()
        bytes[18] = (width shr 8).toByte(); bytes[19] = width.toByte()
        bytes[20] = (height shr 24).toByte(); bytes[21] = (height shr 16).toByte()
        bytes[22] = (height shr 8).toByte(); bytes[23] = height.toByte()
        return bytes
    }

    private fun validatorWith(files: Map<String, ByteArray>): ModelPackageValidator {
        return ModelPackageValidator.create { path -> files[path] }
    }

    @Test
    fun validModelPackagePassesValidation() {
        val validator = validatorWith(files)
        val result = validator.validate(validKaiManifest, validModel3Json)

        val pkg = when (result) {
            is Either.Right -> result.value as ModelPackageValidator.ValidatedModelPackage
            is Either.Left -> throw AssertionError("Expected Right, got Left: ${result.value}")
        }
        assertThat(pkg.manifest.modelId).isEqualTo("test-character")
        assertThat(pkg.manifest.motions["idle"]?.supported).isTrue()
        assertThat(pkg.manifest.parameters).contains("ParamMouthOpenY")
    }

    @Test
    fun missingMocFileFailsValidation() {
        val missingMoc = files - "model.moc3"
        val validator = validatorWith(missingMoc)
        val result = validator.validate(validKaiManifest, validModel3Json)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("Missing file")
    }

    @Test
    fun shaMismatchFailsValidation() {
        val badDigest = sha256HexBytes("wrong-digest".toByteArray())
        val badKaiManifest = validKaiManifest.replace(sha256HexBytes("moc-bytes".toByteArray()), badDigest)
        val validator = validatorWith(files)
        val result = validator.validate(badKaiManifest, validModel3Json)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("SHA-256 mismatch")
    }

    @Test
    fun pathTraversalIsRejected() {
        val traversalManifest = """
            {
              "modelId": "test-character",
              "sha256": {
                "../etc/passwd": "${sha256Hex("x")}"
              }
            }
        """.trimIndent()
        val traversalModel3 = """
            {
              "FileReferences": {
                "Moc": "../etc/passwd",
                "Textures": ["textures/texture_00.png"]
              },
              "Groups": [
                {"Name": "LipSync", "Ids": ["ParamMouthOpenY"]}
              ],
              "Motions": {
                "Idle": [{"File": "motions/idle.motion3.json"}]
              }
            }
        """.trimIndent()
        val validator = validatorWith(files)
        val result = validator.validate(traversalManifest, traversalModel3)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("traversal")
    }

    @Test
    fun missingLipSyncParamMouthOpenYFails() {
        val noLipSyncModel3 = """
            {
              "FileReferences": {
                "Moc": "model.moc3",
                "Textures": ["textures/texture_00.png"]
              },
              "Groups": [
                {"Name": "EyeBlink", "Ids": ["ParamEyeLOpen"]}
              ],
              "Motions": {
                "Idle": [{"File": "motions/idle.motion3.json"}]
              }
            }
        """.trimIndent()
        val validator = validatorWith(files)
        val result = validator.validate(validKaiManifest, noLipSyncModel3)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("ParamMouthOpenY")
    }

    @Test
    fun missingIdleMotionFails() {
        val noIdleModel3 = """
            {
              "FileReferences": {
                "Moc": "model.moc3",
                "Textures": ["textures/texture_00.png"]
              },
              "Groups": [
                {"Name": "LipSync", "Ids": ["ParamMouthOpenY"]}
              ],
              "Motions": {
                "Listening": [{"File": "motions/listening.motion3.json"}]
              }
            }
        """.trimIndent()
        val validator = validatorWith(files)
        val result = validator.validate(validKaiManifest, noIdleModel3)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("Idle")
    }

    @Test
    fun unsupportedGestureStaysSupportedFalse() {
        val validator = validatorWith(files)
        val result = validator.validate(validKaiManifest, validModel3Json)

        val pkg = when (result) {
            is Either.Right -> result.value as ModelPackageValidator.ValidatedModelPackage
            is Either.Left -> throw AssertionError("Expected Right, got Left: ${result.value}")
        }
        assertThat(pkg.manifest.motions["wave"]?.supported).isFalse()
        assertThat(pkg.manifest.motions["nod"]?.supported).isFalse()
    }

    @Test
    fun tooManyTexturesFails() {
        val texturePaths = listOf("t0.png", "t1.png", "t2.png", "t3.png", "t4.png")
        val manyFiles = files + texturePaths.associateWith { validPngBytes(64, 64) }
        val textureJson = texturePaths.joinToString(", ") { "\"$it\"" }
        val textureDigests = texturePaths.joinToString(", ") {
            val bytes = manyFiles[it]!!
            "\"$it\": \"${sha256HexBytes(bytes)}\""
        }
        val manyTexturesModel3 = """
            {
              "FileReferences": {
                "Moc": "model.moc3",
                "Textures": [$textureJson]
              },
              "Groups": [
                {"Name": "LipSync", "Ids": ["ParamMouthOpenY"]}
              ],
              "Motions": {
                "Idle": [{"File": "motions/idle.motion3.json"}]
              }
            }
        """.trimIndent()
        val manyManifest = """
            {
              "modelId": "test-character",
              "sha256": {
                "model.moc3": "${sha256Hex("moc-bytes")}",
                $textureDigests,
                "motions/idle.motion3.json": "${sha256Hex("idle-motion")}"
              }
            }
        """.trimIndent()
        val validator = validatorWith(manyFiles)
        val result = validator.validate(manyManifest, manyTexturesModel3)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("Texture count")
    }

    @Test
    fun oversizedTextureFails() {
        val bigTextureModel3 = """
            {
              "FileReferences": {
                "Moc": "model.moc3",
                "Textures": ["textures/big.png"]
              },
              "Groups": [
                {"Name": "LipSync", "Ids": ["ParamMouthOpenY"]}
              ],
              "Motions": {
                "Idle": [{"File": "motions/idle.motion3.json"}]
              }
            }
        """.trimIndent()
        val bigFiles = files + ("textures/big.png" to validPngBytes(4096, 4096))
        val bigManifest = """
            {
              "modelId": "test-character",
              "sha256": {
                "model.moc3": "${sha256Hex("moc-bytes")}",
                "textures/big.png": "${sha256HexBytes(validPngBytes(4096, 4096))}",
                "motions/idle.motion3.json": "${sha256Hex("idle-motion")}"
              }
            }
        """.trimIndent()
        val validator = validatorWith(bigFiles)
        val result = validator.validate(bigManifest, bigTextureModel3)

        val failure = when (result) {
            is Either.Left -> result.value as ModelPackageValidator.ValidationFailure
            is Either.Right -> throw AssertionError("Expected Left, got Right")
        }
        assertThat(failure.reason).contains("exceeds")
    }

    @Test
    fun validateOrFallbackTriggersControllerOnFailure() {
        val controller = DefaultAvatarController()
        val validator = validatorWith(files - "model.moc3")
        val pkg = validator.validateOrFallback(validKaiManifest, validModel3Json, controller)

        assertThat(pkg).isNull()
        assertThat(controller.state.value.qualityProfile).isEqualTo(QualityProfile.STATIC_FALLBACK)
        assertThat(controller.state.value.mode).isEqualTo(PresentationMode.RENDERER_FALLBACK)
        assertThat(controller.getRuntimeDiagnostics().lastFallbackReason).contains("model_validation")
    }
}
