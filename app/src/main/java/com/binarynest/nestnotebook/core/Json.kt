package com.binarynest.nestnotebook.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

private val lenient = Json { ignoreUnknownKeys = true }

/** @throws IllegalArgumentException when [text] is not JSON. */
internal fun parseJson(text: String): JsonElement = lenient.parseToJsonElement(text)

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray
internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
internal fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull
