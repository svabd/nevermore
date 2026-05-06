package com.datapackconverter

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.encodeToString

object PackMetaConverter {

    // 26.1.2 data pack format is 101 major
    private const val TARGET_MAJOR = 101
    private const val TARGET_MINOR = 1

    fun convert(text: String, report: ConversionReport): String {

        val root: JsonObject = try {
            Json.decodeFromString(text)
        } catch (e: Exception) {
            report.error("pack.mcmeta", "Failed to parse JSON: ${e.message}")
            return text
        }

        val pack = root["pack"]?.jsonObject ?: run {
            report.error("pack.mcmeta", "Missing 'pack' object")
            return text
        }

        val oldFormat = pack["pack_format"]?.toString() ?: "unknown"

        // Build new pack object: drop old format fields, add new-style min/max format arrays
        val newPackEntries = pack.toMutableMap()
        newPackEntries.remove("pack_format")
        newPackEntries.remove("supported_formats")
        newPackEntries.remove("min_format")
        newPackEntries.remove("max_format")

        newPackEntries["min_format"] = JsonArray(listOf(JsonPrimitive(TARGET_MAJOR), JsonPrimitive(TARGET_MINOR)))
        newPackEntries["max_format"] = JsonArray(listOf(JsonPrimitive(TARGET_MAJOR), JsonPrimitive(TARGET_MINOR)))

        // Build new root with updated pack
        val newRootEntries = root.toMutableMap()
        newRootEntries["pack"] = JsonObject(newPackEntries)
        val newRoot = JsonObject(newRootEntries)

        report.change(
            "pack.mcmeta",
            "Updated pack format from $oldFormat to [$TARGET_MAJOR, $TARGET_MINOR] (26.1.2 style min_format/max_format)"
        )

        return Json.encodeToString(newRoot)
    }
}
