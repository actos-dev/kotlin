buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath("org.openapitools:openapi-generator-gradle-plugin:7.12.0")
    }
}

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import org.openapitools.generator.gradle.plugin.tasks.GenerateTask


val specFile =
    providers.provider {
        val overridePath = providers.gradleProperty("openapiSpec").orNull
        if (!overridePath.isNullOrBlank()) {
            rootProject.file(overridePath)
        } else {
            rootProject.file("gradle/openapi.json")
        }
    }

val normalizedSpecFile = layout.buildDirectory.file("generated/openapi-spec/normalized-openapi.json")

/**
 * OpenAPI Generator 7.12.0 drops nullability (`type: ["string", "null"]`) on properties
 * inherited through OpenAPI 3.1 `allOf` composition (e.g. `CommunityDetail`). Flattening
 * single-level `allOf` objects into plain schemas preserves the exact nullability declared
 * in `gradle/openapi.json` without editing the committed spec copy.
 */
val prepareOpenApiSpec =
    tasks.register("prepareOpenApiSpec") {
        group = "openapi"
        description = "Flattens OpenAPI 3.1 allOf schemas so generated Kotlin models preserve nullability"
        inputs.file(specFile)
        outputs.file(normalizedSpecFile)

        doLast {
            val mapper = ObjectMapper()
            val root = mapper.readTree(specFile.get()) as ObjectNode
            val schemas = root.path("components").path("schemas") as? ObjectNode
            if (schemas != null) {
                for (name in schemas.fieldNames().asSequence().toList()) {
                    val schema = schemas.get(name) as? ObjectNode ?: continue
                    val allOf = schema.get("allOf") as? ArrayNode ?: continue
                    val mergedProps = mapper.createObjectNode()
                    val mergedRequired = linkedSetOf<String>()
                    var canFlatten = true

                    for (part in allOf) {
                        val partObj =
                            when {
                                part.has("\$ref") -> {
                                    val ref = part.get("\$ref").asText()
                                    val prefix = "#/components/schemas/"
                                    if (!ref.startsWith(prefix)) {
                                        canFlatten = false
                                        break
                                    }
                                    schemas.get(ref.removePrefix(prefix)) as? ObjectNode
                                }
                                part is ObjectNode -> part
                                else -> null
                            }
                        if (partObj == null || partObj.has("allOf")) {
                            canFlatten = false
                            break
                        }
                        val props = partObj.get("properties") as? ObjectNode
                        if (props != null) {
                            props.fields().forEachRemaining { (k, v) -> mergedProps.set<JsonNode>(k, v) }
                        }
                        val req = partObj.get("required") as? ArrayNode
                        req?.forEach { mergedRequired.add(it.asText()) }
                    }

                    if (canFlatten && mergedProps.size() > 0) {
                        val flattened = mapper.createObjectNode()
                        schema.fields().forEachRemaining { (k, v) ->
                            if (k != "allOf") flattened.set<JsonNode>(k, v)
                        }
                        flattened.put("type", "object")
                        flattened.set<JsonNode>("properties", mergedProps)
                        if (mergedRequired.isNotEmpty()) {
                            val reqArray = mapper.createArrayNode()
                            mergedRequired.forEach { reqArray.add(it) }
                            flattened.set<JsonNode>("required", reqArray)
                        }
                        schemas.set<JsonNode>(name, flattened)
                    }
                }
            }

            // Deduplicate repeated operationIds (e.g. actor vs community banner endpoints)
            // so full OpenAPI spec validation stays enabled while keeping gradle/openapi.json verbatim.
            val paths = root.path("paths") as? ObjectNode
            if (paths != null) {
                val seenOperationIds = mutableSetOf<String>()
                val httpMethods = setOf("get", "post", "put", "patch", "delete", "head", "options", "trace")
                for (path in paths.fieldNames().asSequence().toList()) {
                    val pathItem = paths.get(path) as? ObjectNode ?: continue
                    for (method in pathItem.fieldNames().asSequence().toList()) {
                        if (method.lowercase() !in httpMethods) continue
                        val op = pathItem.get(method) as? ObjectNode ?: continue
                        val opId = op.get("operationId")?.asText() ?: continue
                        if (!seenOperationIds.add(opId)) {
                            var suffix = 2
                            var candidate = "${opId}_$suffix"
                            while (!seenOperationIds.add(candidate)) {
                                suffix++
                                candidate = "${opId}_$suffix"
                            }
                            op.put("operationId", candidate)
                        }
                    }
                }
            }

            val outFile = normalizedSpecFile.get().asFile
            outFile.parentFile.mkdirs()
            mapper.writerWithDefaultPrettyPrinter().writeValue(outFile, root)
        }
    }

val warningHeader =
    """
    // GENERATED BY OPENAPI-GENERATOR — DO NOT EDIT MANUALLY
    // ÜRETİLDİ — elle düzenleme

    """.trimIndent()

val modelTargetDir = rootProject.file("src/main/kotlin/dev/actos/model")

val openApiGenerateModels =
    tasks.register<GenerateTask>("openApiGenerateModels") {
        group = "openapi"
        description = "Generates Kotlin models from the OpenAPI specification"
        dependsOn(prepareOpenApiSpec)

        generatorName.set("kotlin")
        inputSpec.set(normalizedSpecFile.map { it.asFile.absolutePath })
        outputDir.set(layout.buildDirectory.dir("generated/openapi").map { it.asFile.absolutePath })
        packageName.set("dev.actos")
        modelPackage.set("dev.actos.model")
        globalProperties.set(
            mapOf(
                "models" to "",
                "modelDocs" to "false",
                "modelTests" to "false",
            ),
        )
        configOptions.set(
            mapOf(
                "serializationLibrary" to "kotlinx_serialization",
                "enumPropertyNaming" to "UPPERCASE",
                "explicitApi" to "true",
            ),
        )
    }

val generateModels =
    tasks.register("generateModels") {
        group = "openapi"
        description = "Generates Kotlin models and synchronizes them to src/main/kotlin/dev/actos/model"
        dependsOn(openApiGenerateModels)

        doLast {
            val generatedDir = layout.buildDirectory.dir("generated/openapi/src/main/kotlin/dev/actos/model").get().asFile
            if (!generatedDir.exists()) {
                throw GradleException("Generated directory does not exist: ${generatedDir.absolutePath}")
            }

            modelTargetDir.mkdirs()

            // Remove existing model files in destination
            modelTargetDir.listFiles()?.filter { it.extension == "kt" }?.forEach { it.delete() }

            val generatedFiles = generatedDir.listFiles()?.filter { it.extension == "kt" } ?: emptyList()
            for (file in generatedFiles) {
                val content = file.readText()
                val finalContent =
                    if (content.startsWith(warningHeader)) {
                        content
                    } else {
                        warningHeader + content
                    }
                val destFile = File(modelTargetDir, file.name)
                destFile.writeText(finalContent)
            }
            logger.lifecycle("Successfully generated and synchronized ${generatedFiles.size} models to ${modelTargetDir.path}")
        }
    }

val openApiGenerateCheck =
    tasks.register<GenerateTask>("openApiGenerateCheck") {
        group = "verification"
        description = "Generates Kotlin models into a check directory for drift verification"
        dependsOn(prepareOpenApiSpec)

        generatorName.set("kotlin")
        inputSpec.set(normalizedSpecFile.map { it.asFile.absolutePath })
        outputDir.set(layout.buildDirectory.dir("generated/openapi-check").map { it.asFile.absolutePath })
        packageName.set("dev.actos")
        modelPackage.set("dev.actos.model")
        globalProperties.set(
            mapOf(
                "models" to "",
                "modelDocs" to "false",
                "modelTests" to "false",
            ),
        )
        configOptions.set(
            mapOf(
                "serializationLibrary" to "kotlinx_serialization",
                "enumPropertyNaming" to "UPPERCASE",
                "explicitApi" to "true",
            ),
        )
    }

val checkGeneratedModels =
    tasks.register("checkGeneratedModels") {
        group = "verification"
        description = "Verifies that models in src/main/kotlin/dev/actos/model match openapi.json specification without drift"
        dependsOn(openApiGenerateCheck)

        doLast {
            val checkDir = layout.buildDirectory.dir("generated/openapi-check/src/main/kotlin/dev/actos/model").get().asFile
            if (!checkDir.exists()) {
                throw GradleException("Generated check directory does not exist: ${checkDir.absolutePath}")
            }

            val checkFiles = checkDir.listFiles()?.filter { it.extension == "kt" }?.associateBy { it.name } ?: emptyMap()
            val currentFiles = modelTargetDir.listFiles()?.filter { it.extension == "kt" }?.associateBy { it.name } ?: emptyMap()

            val missingInCurrent = checkFiles.keys - currentFiles.keys
            val extraInCurrent = currentFiles.keys - checkFiles.keys
            val modifiedFiles = mutableListOf<String>()

            for ((name, file) in checkFiles) {
                val currentFile = currentFiles[name] ?: continue
                val raw = file.readText()
                val expectedContent = if (raw.startsWith(warningHeader)) raw else warningHeader + raw
                val actualContent = currentFile.readText()
                if (expectedContent != actualContent) {
                    modifiedFiles.add(name)
                }
            }

            if (missingInCurrent.isNotEmpty() || extraInCurrent.isNotEmpty() || modifiedFiles.isNotEmpty()) {
                val report = buildString {
                    appendLine("Model drift detected! Generated models in src/main/kotlin/dev/actos/model do not match openapi.json.")
                    if (missingInCurrent.isNotEmpty()) {
                        appendLine("  Missing models: ${missingInCurrent.joinToString(", ")}")
                    }
                    if (extraInCurrent.isNotEmpty()) {
                        appendLine("  Extra models: ${extraInCurrent.joinToString(", ")}")
                    }
                    if (modifiedFiles.isNotEmpty()) {
                        appendLine("  Modified models: ${modifiedFiles.joinToString(", ")}")
                    }
                    appendLine("Run './gradlew generateModels' to synchronize models.")
                }
                throw GradleException(report)
            }
            logger.lifecycle("Model verification passed: ${checkFiles.size} models are up to date.")
        }
    }

tasks.named("check") {
    dependsOn(checkGeneratedModels)
}
