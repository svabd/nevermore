package com.datapackconverter

import ConversionReport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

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

        val oldFormat = pack.get("pack_format").toString().toInt()

        // Remove old format fields
        pack.minus("pack_format")
        pack.minus("supported_formats")
        pack.minus("min_format")
        pack.minus("max_format")

        // Add new-style min/max format arrays (26.1 style: [major, minor])
        pack.plus((Pair("min_format", JsonArray(listOf()).apply {
            plus(TARGET_MAJOR)
            plus(TARGET_MINOR)
        })))
        pack.plus((Pair("max_format", JsonArray(listOf()).apply {
            plus(TARGET_MAJOR)
            plus(TARGET_MINOR)
        })))

        report.change(
            "pack.mcmeta",
            "Updated pack format from $oldFormat to [$TARGET_MAJOR, $TARGET_MINOR] (26.1.2 style min_format/max_format)"
        )

        return Json.encodeToString(root)
    }
}