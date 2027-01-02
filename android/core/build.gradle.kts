import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.openapi.generator)
}

val generatedApiDir = layout.buildDirectory.dir("generated/openapi")
val sourceSpec = rootProject.file("../../server/openapi/openapi.json")
val clientSpec = layout.buildDirectory.file("openapi/openapi.client.json")

/**
 * Spec adjustments for the `kotlin` generator + kotlinx.serialization (OpenAPI 3.1):
 * - the generator wrongly turns `additionalProperties: false` into inheritance from HashMap → we remove it,
 * - kotlinx cannot serialize free-form objects / arbitrary values (`{}`, `additionalProperties: {}`)
 *   as `Map<String, Any>` → we replace them with a reference to JsonObject / JsonElement.
 * The API content does not change, only the types.
 */
val schemaKeys = setOf("schema", "items", "additionalProperties", "not")
val schemaListKeys = setOf("oneOf", "anyOf", "allOf", "prefixItems")
val schemaMapKeys = setOf("properties", "schemas")

/** Walks any node; [isSchema] = the node is in a schema position. */
fun normalize(node: Any?, isSchema: Boolean): Any? = when (node) {
    is Map<*, *> -> {
        val map = node.entries.associate { (k, v) -> k as String to v }.toMutableMap()
        if (isSchema) normalizeSchema(map) else map.mapValues { (k, v) -> normalizeChild(k, v) }
    }
    is List<*> -> node.map { normalize(it, isSchema) }
    else -> node
}

fun normalizeChild(key: String, value: Any?): Any? = when {
    key == "example" || key == "examples" -> value
    key in schemaKeys && value is Map<*, *> -> normalize(value, isSchema = true)
    key in schemaListKeys && value is List<*> -> value.map { normalize(it, isSchema = true) }
    key in schemaMapKeys && value is Map<*, *> ->
        value.entries.associate { (k, v) -> k as String to normalize(v, isSchema = true) }
    else -> normalize(value, isSchema = false)
}

fun normalizeSchema(map: MutableMap<String, Any?>): Any? {
    val types = when (val t = map["type"]) {
        is String -> listOf(t)
        is List<*> -> t.filterIsInstance<String>()
        else -> emptyList()
    }.filter { it != "null" }
    val structural = listOf("properties", "\$ref", "oneOf", "anyOf", "allOf", "enum", "items", "const")
    val additional = map["additionalProperties"]
    val freeAdditional = additional == null || additional == true || (additional is Map<*, *> && additional.isEmpty())
    val isFreeObject = types == listOf("object") && structural.none { it in map } && freeAdditional
    val isAnyValue = types.isEmpty() && map.keys.all { it == "description" || it == "title" }
    return when {
        isFreeObject -> mapOf("\$ref" to "#/components/schemas/KinovnaJsonObject")
        isAnyValue -> mapOf("\$ref" to "#/components/schemas/KinovnaJsonElement")
        else -> {
            if (additional == false || additional == true) map.remove("additionalProperties")
            map.mapValues { (k, v) -> normalizeChild(k, v) }
        }
    }
}

val prepareSpec = tasks.register("prepareKinovnaSpec") {
    inputs.file(sourceSpec)
    outputs.file(clientSpec)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val spec = groovy.json.JsonSlurper().parse(sourceSpec, "UTF-8") as MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val components = spec["components"] as MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val schemas = (normalizeChild("schemas", components["schemas"]) as Map<String, Any?>).toMutableMap()
        schemas["KinovnaJsonObject"] = mapOf("type" to "object")
        schemas["KinovnaJsonElement"] = mapOf("type" to "object", "description" to "Any JSON value.")
        components["schemas"] = schemas
        spec["paths"] = normalize(spec["paths"], isSchema = false)
        val out = clientSpec.get().asFile
        out.parentFile.mkdirs()
        out.writeText(groovy.json.JsonOutput.toJson(spec), Charsets.UTF_8)
    }
}

// The API client is generated from openapi/openapi.json (source of truth). No hand-written DTOs.
// The client app only needs the non-administrator parts of the API.
val generateApi = tasks.register<GenerateTask>("generateKinovnaApi") {
    dependsOn(prepareSpec)
    // A body referencing the mapped schema (KinovnaJsonObject) is named `body: kotlin.Any` by the generator;
    // kotlinx has no serializer for Any → we fix the type to JsonObject.
    doLast {
        generatedApiDir.get().asFile.walk().filter { it.isFile && it.name.endsWith("Api.kt") }.forEach { file ->
            val text = file.readText()
            val fixed = text.replace("@Body body: kotlin.Any", "@Body body: kotlinx.serialization.json.JsonObject")
            if (fixed != text) file.writeText(fixed)
        }
        // Tolerance for an older server: required boolean fields and lists get a default value
        // (false / empty list). When the deployed server does not send them yet, the client does not crash;
        // the types stay non-nullable. Other required fields stay required.
        val booleanField = Regex("""(
\s+(?:@Contextual )?@SerialName\(value = "[^"]+"\)
\s+val \w+: kotlin\.Boolean)(,|
)""")
        val listField = Regex("""(
\s+(?:@Contextual )?@SerialName\(value = "[^"]+"\)
\s+val \w+: kotlin\.collections\.List<[^
]*>)(,|
)""")
        generatedApiDir.get().asFile.walk().filter { it.isFile && it.parentFile.name == "model" }.forEach { file ->
            val text = file.readText()
            val fixed = text
                .replace(booleanField) { "${it.groupValues[1]} = false${it.groupValues[2]}" }
                .replace(listField) { "${it.groupValues[1]} = emptyList()${it.groupValues[2]}" }
            if (fixed != text) file.writeText(fixed)
        }
    }
    generatorName.set("kotlin")
    inputSpec.set(clientSpec.get().asFile.invariantSeparatorsPath)
    validateSpec.set(false)
    outputDir.set(generatedApiDir.get().asFile.absolutePath)
    packageName.set("cz.kinovna.api")
    apiPackage.set("cz.kinovna.api.endpoints")
    modelPackage.set("cz.kinovna.api.model")
    library.set("jvm-retrofit2")
    cleanupOutput.set(true)
    // PairPollResponse and RegisterResponse are a oneOf (pending | approved/active + tokens), the generator merges
    // them into a single class with required tokens. The client reads them as a JsonObject and decodes the
    // approved variant into the generated TokenResponse.
    schemaMappings.set(
        mapOf(
            "PairPollResponse" to "kotlinx.serialization.json.JsonObject",
            "RegisterResponse" to "kotlinx.serialization.json.JsonObject",
            "KinovnaJsonObject" to "kotlinx.serialization.json.JsonObject",
            "KinovnaJsonElement" to "kotlinx.serialization.json.JsonElement",
        ),
    )
    globalProperties.set(
        mapOf(
            "apis" to "Auth,Me,Setup,System,Library,Sections,Watch,Lists,Playback,Events,Subtitles,People,Clients,Profiles",
            "models" to "",
            "supportingFiles" to "",
            "apiDocs" to "false",
            "modelDocs" to "false",
            "apiTests" to "false",
            "modelTests" to "false",
        ),
    )
    configOptions.set(
        mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "useCoroutines" to "true",
            "dateLibrary" to "string",
            "enumPropertyNaming" to "UPPERCASE",
            "omitGradleWrapper" to "true",
            "omitGradlePluginVersions" to "true",
            "sourceFolder" to "src/main/kotlin",
        ),
    )
}

android {
    namespace = "cz.kinovna.core"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].java.srcDir(generatedApiDir.map { it.dir("src/main/kotlin") })

    testOptions.unitTests.isReturnDefaultValues = true
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-opt-in=kotlinx.serialization.ExperimentalSerializationApi")
    }
}

tasks.named("preBuild") { dependsOn(generateApi) }

dependencies {
    // Route arguments shared by phone and TV (LibraryViewModel.kindArgument).
    implementation(libs.androidx.navigation.compose)
    api(libs.kotlinx.coroutines.android)
    api(libs.kotlinx.serialization.json)
    api(libs.retrofit)
    api(libs.okhttp)
    api(libs.androidx.appcompat)
    api(libs.androidx.lifecycle.viewmodel)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.retrofit.scalars)
    api(libs.coil.core)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.okhttp.logging)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.tink.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.mockk)
}
