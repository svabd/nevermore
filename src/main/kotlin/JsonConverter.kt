package com.datapackconverter

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.encodeToString

object JsonConverter {

    private val json = Json { prettyPrint = false; isLenient = true }

    fun convert(text: String, path: String, report: ConversionReport): String {
        val root: JsonObject = try {
            json.decodeFromString(text)
        } catch (e: Exception) {
            report.error(path, "JSON parse error (strict mode enforced in 1.21.6+): ${e.message}")
            return text
        }

        val normalizedPath = path.replace('\\', '/')

        val result: JsonObject = when {
            normalizedPath.contains("/recipe/") || normalizedPath.contains("/recipes/") ->
                convertRecipe(root, path, report)
            normalizedPath.contains("/loot_table/") || normalizedPath.contains("/loot_tables/") ->
                convertLootTable(root, path, report)
            normalizedPath.contains("/advancement/") || normalizedPath.contains("/advancements/") ->
                convertAdvancement(root, path, report)
            normalizedPath.contains("/dimension_type/") ->
                convertDimensionType(root, path, report)
            normalizedPath.contains("/tags/") ->
                convertTag(root, path, report)
            normalizedPath.contains("/predicate/") || normalizedPath.contains("/predicates/") ->
                convertPredicate(root, path, report)
            normalizedPath.contains("/worldgen/") ->
                convertWorldgen(root, path, report)
            normalizedPath.contains("/item_modifier/") || normalizedPath.contains("/item_modifiers/") ->
                convertItemModifier(root, path, report)
            else -> root
        }

        return json.encodeToString(result)
    }

    // Helper: build a new JsonObject with modifications applied to an existing one
    private fun JsonObject.mutate(block: MutableMap<String, JsonElement>.() -> Unit): JsonObject {
        val map = this.toMutableMap()
        map.block()
        return JsonObject(map)
    }

    // ─── Recipes ─────────────────────────────────────────────────────────────────

    private fun convertRecipe(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = obj

        // 1.20.5: result.item → result.id
        val resultObj = result["result"]?.jsonObject
        if (resultObj != null && resultObj.containsKey("item") && !resultObj.containsKey("id")) {
            val newResultObj = resultObj.mutate {
                put("id", resultObj["item"]!!)
                remove("item")
            }
            result = result.mutate { put("result", newResultObj) }
            report.change(path, "Recipe result: 'item' field renamed to 'id'")
        }

        val type = result["type"]?.jsonPrimitive?.content

        if (type == "minecraft:smithing_trim") {
            val template = result["template"]?.jsonObject
            if (template != null && template.containsKey("item")) {
                report.warn(path, "REVIEW: Trim pattern template_item may need updating for 1.21.5+ format.")
            }
        }

        // 1.20.5: stonecutter result.item → result.id (same fix)
        if (type == "minecraft:stonecutting") {
            val r = result["result"]?.jsonObject
            if (r != null && r.containsKey("item") && !r.containsKey("id")) {
                val newR = r.mutate {
                    put("id", r["item"]!!)
                    remove("item")
                }
                result = result.mutate { put("result", newR) }
                report.change(path, "Stonecutter recipe result.item → result.id")
            }
        }

        return result
    }

    // ─── Loot Tables ─────────────────────────────────────────────────────────────

    private fun convertLootTable(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        val pools = obj["pools"]?.jsonArray ?: return obj

        val newPools = JsonArray(pools.map { pool ->
            val poolObj = pool.jsonObject
            val entries = poolObj["entries"]?.jsonArray
            val newEntries = entries?.let { arr ->
                JsonArray(arr.map { convertLootEntry(it.jsonObject, path, report) })
            }
            val newConditions = convertConditionsArray(poolObj["conditions"]?.jsonArray, path, report)

            poolObj.mutate {
                if (newEntries != null) put("entries", newEntries)
                if (newConditions != null) put("conditions", newConditions)
            }
        })

        return obj.mutate { put("pools", newPools) }
    }

    private fun convertLootEntry(entry: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = entry

        val newConditions = convertConditionsArray(result["conditions"]?.jsonArray, path, report)
        if (newConditions != null) result = result.mutate { put("conditions", newConditions) }

        val functions = result["functions"]?.jsonArray ?: return result
        val newFunctions = JsonArray(functions.map { fn ->
            var fnObj = fn.jsonObject
            val fnType = fnObj["function"]?.jsonPrimitive?.content

            // set_nbt → set_components (1.20.5)
            if (fnType == "minecraft:set_nbt") {
                fnObj = fnObj.mutate {
                    put("function", JsonPrimitive("minecraft:set_components"))
                    remove("tag")
                }
                report.warn(
                    path,
                    "MANUAL: loot function 'set_nbt' renamed to 'set_components' and uses component format. " +
                            "Manual conversion of 'tag' field required."
                )
            }

            // set_attributes: format changed in 1.21
            if (fnType == "minecraft:set_attributes") {
                val modifiers = fnObj["modifiers"]?.jsonArray
                if (modifiers != null) {
                    val newModifiers = JsonArray(modifiers.map { mod ->
                        var modObj = mod.jsonObject
                        // UUID → id
                        if (modObj.containsKey("uuid") && !modObj.containsKey("id")) {
                            val uuid = modObj["uuid"]!!.jsonPrimitive.content
                            modObj = modObj.mutate {
                                put("id", JsonPrimitive("converted:${uuid.replace("-", "_")}"))
                                remove("uuid")
                            }
                            report.change(path, "loot set_attributes: uuid → id (REVIEW: pick proper namespace:id)")
                        }
                        // name field removed
                        if (modObj.containsKey("name")) {
                            modObj = modObj.mutate { remove("name") }
                            report.change(path, "loot set_attributes: removed deprecated 'name' field")
                        }
                        // operation values
                        val op = modObj["operation"]?.jsonPrimitive?.content
                        val opMapped = when (op) {
                            "addition" -> "add_value"
                            "multiply_base" -> "add_multiplied_base"
                            "multiply_total" -> "add_multiplied_total"
                            else -> null
                        }
                        if (opMapped != null) {
                            modObj = modObj.mutate { put("operation", JsonPrimitive(opMapped)) }
                            report.change(path, "loot set_attributes operation: $op → $opMapped")
                        }
                        modObj
                    })
                    fnObj = fnObj.mutate { put("modifiers", newModifiers) }
                }
            }

            // damage_item → change_item_damage (1.21)
            if (fnType == "minecraft:damage_item") {
                fnObj = fnObj.mutate { put("function", JsonPrimitive("minecraft:change_item_damage")) }
                report.change(path, "loot function damage_item → change_item_damage")
            }

            fnObj
        })

        return result.mutate { put("functions", newFunctions) }
    }

    private fun convertConditionsArray(conditions: JsonArray?, path: String, report: ConversionReport): JsonArray? {
        if (conditions == null) return null
        val newConditions = JsonArray(conditions.map { cond ->
            var condObj = cond.jsonObject
            val condType = condObj["condition"]?.jsonPrimitive?.content

            if (condType == "minecraft:time_check" && !condObj.containsKey("clock")) {
                condObj = condObj.mutate { put("clock", JsonPrimitive("minecraft:overworld")) }
                report.change(path, "time_check predicate: added required 'clock' field = minecraft:overworld")
            }

            if (condType == "minecraft:entity_properties") {
                report.note(path, "REVIEW: stepping_on entity predicate now only evaluates true if entity is on ground (1.21+).")
            }

            condObj
        })
        return newConditions
    }

    // ─── Advancements ────────────────────────────────────────────────────────────

    private fun convertAdvancement(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = obj

        // 1.21.5: background field no longer has textures/ prefix and .png suffix
        val display = result["display"]?.jsonObject
        if (display != null) {
            val bg = display["background"]?.jsonPrimitive?.content
            if (bg != null && bg.startsWith("textures/") && bg.endsWith(".png")) {
                val stripped = bg.removePrefix("textures/").removeSuffix(".png")
                val newDisplay = display.mutate { put("background", JsonPrimitive(stripped)) }
                result = result.mutate { put("display", newDisplay) }
                report.change(path, "Advancement background: removed textures/ prefix and .png suffix → $stripped")
            }
        }

        // killed_by_crossbow → killed_by_arrow
        val criteria = result["criteria"]?.jsonObject
        if (criteria != null) {
            val newCriteria = JsonObject(criteria.mapValues { (_, criterion) ->
                val cObj = criterion.jsonObject
                if (cObj["trigger"]?.jsonPrimitive?.content == "minecraft:killed_by_crossbow") {
                    report.change(path, "Advancement trigger killed_by_crossbow → killed_by_arrow")
                    cObj.mutate { put("trigger", JsonPrimitive("minecraft:killed_by_arrow")) }
                } else {
                    cObj
                }
            })
            result = result.mutate { put("criteria", newCriteria) }
        }

        return result
    }

    // ─── Dimension Types ─────────────────────────────────────────────────────────

    private fun convertDimensionType(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = obj

        if (!result.containsKey("has_ender_dragon_fight")) {
            result = result.mutate { put("has_ender_dragon_fight", JsonPrimitive(false)) }
            report.change(path, "DimensionType: added required 'has_ender_dragon_fight' = false")
        }

        if (!result.containsKey("default_clock")) {
            result = result.mutate { put("default_clock", JsonPrimitive("minecraft:overworld")) }
            report.change(path, "DimensionType: added 'default_clock' = minecraft:overworld")
        }

        val envAttrFields = listOf("ambient_light", "fog_color", "water_color", "water_fog_color",
            "sky_color", "grass_color_modifier", "effects")
        val movedFields = envAttrFields.filter { result.containsKey(it) }
        if (movedFields.isNotEmpty()) {
            report.warn(
                path,
                "MANUAL REVIEW: Fields ${movedFields.joinToString()} may have moved to Environment Attributes in 1.21.11. " +
                        "See https://minecraft.wiki/w/Environment_attribute"
            )
        }

        return result
    }

    // ─── Tags ─────────────────────────────────────────────────────────────────────

    private val blockTagRenames = mapOf(
        "minecraft:dry_vegetation_may_place_on" to "minecraft:supports_dry_vegetation",
        "minecraft:bamboo_plantable_on" to "minecraft:supports_bamboo",
        "minecraft:small_dripleaf_placeable" to "minecraft:supports_small_dripleaf",
        "minecraft:big_dripleaf_placeable" to "minecraft:supports_big_dripleaf",
        "minecraft:mushroom_grow_block" to "minecraft:overrides_mushroom_light_requirement",
        "minecraft:snow_layer_can_survive_on" to "minecraft:support_override_snow_layer",
        "minecraft:snow_layer_cannot_survive_on" to "minecraft:cannot_support_snow_layer",
        "minecraft:plays_ambient_desert_block_sounds" to "minecraft:triggers_ambient_desert_sand_block_sounds",
    )

    private val itemTagRenames = mapOf(
        "minecraft:enchantable/sword" to "minecraft:enchantable/sweeping",
    )

    private fun convertTag(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        val values = obj["values"]?.jsonArray ?: return obj

        val newValues = JsonArray(values.mapIndexed { _, v ->
            try {
                val str = v.jsonPrimitive.content
                val renamed = blockTagRenames[str] ?: itemTagRenames[str]
                if (renamed != null) {
                    report.change(path, "Tag value renamed: $str → $renamed")
                    JsonPrimitive(renamed)
                } else {
                    if (str == "#minecraft:dirt") {
                        report.warn(path, "REVIEW: #minecraft:dirt tag was split in 26.1. Use #minecraft:substrate_overworld for previous behaviour.")
                    }
                    if (str.contains("dyeable")) {
                        report.warn(path, "REVIEW: #dyeable item tag removed in 26.1 — now controlled by crafting_dye recipe type.")
                    }
                    v
                }
            } catch (e: Exception) {
                v
            }
        })

        return obj.mutate { put("values", newValues) }
    }

    // ─── Predicates ──────────────────────────────────────────────────────────────

    private fun convertPredicate(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = obj

        if (result["condition"]?.jsonPrimitive?.content == "minecraft:time_check") {
            if (!result.containsKey("clock")) {
                result = result.mutate { put("clock", JsonPrimitive("minecraft:overworld")) }
                report.change(path, "time_check predicate: added required 'clock' = minecraft:overworld")
            }
        }

        // Entity sub-predicates removed in 1.21
        val removedSubPredicates = setOf("axolotl", "fox", "mooshroom", "rabbit", "horse",
            "llama", "villager", "parrot", "salmon", "tropical_fish", "painting",
            "cat", "frog", "wolf", "pig")
        try {
            val entityTypeStr = result["entity"]?.jsonObject
                ?.get("type_specific")?.jsonObject
                ?.get("type")?.jsonPrimitive?.content
                ?.removePrefix("minecraft:")
            if (entityTypeStr != null && entityTypeStr in removedSubPredicates) {
                report.warn(
                    path,
                    "REVIEW: Entity sub-predicate for '$entityTypeStr' was removed in 1.21. " +
                            "Use 'components' predicate + variant entity components instead."
                )
            }
        } catch (e: Exception) {
            // ignore — not all predicates have entity.type_specific.type
        }

        return result
    }

    // ─── Worldgen ────────────────────────────────────────────────────────────────

    private val featureRenames = mapOf(
        "minecraft:forest_rock" to "minecraft:block_blob",
        "minecraft:ice_spike" to "minecraft:spike",
    )

    private val removedFeatureTypes = setOf(
        "minecraft:flower",
        "minecraft:flower_no_bonemeal",
        "minecraft:random_patch",
    )

    private fun convertWorldgen(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        var result = obj
        val featureType = result["type"]?.jsonPrimitive?.content

        val renamed = featureRenames[featureType]
        if (renamed != null) {
            result = result.mutate { put("type", JsonPrimitive(renamed)) }
            report.change(path, "Worldgen feature type: $featureType → $renamed")
        }

        if (featureType in removedFeatureTypes) {
            report.warn(
                path,
                "MANUAL REQUIRED: Feature type '$featureType' was removed in 26.1. " +
                        "Replace with 'count' + 'random_offset' placement modifier sequence."
            )
        }

        // forest_rock → block_blob: needs new can_place_on field
        if (featureType == "minecraft:forest_rock") {
            val config = result["config"]?.jsonObject
            if (config != null && !config.containsKey("can_place_on")) {
                val canPlaceOn = JsonObject(mapOf(
                    "type" to JsonPrimitive("minecraft:matching_blocks"),
                    "blocks" to JsonArray(listOf(JsonPrimitive("minecraft:grass_block")))
                ))
                val newConfig = config.mutate { put("can_place_on", canPlaceOn) }
                result = result.mutate { put("config", newConfig) }
                report.change(path, "block_blob (ex-forest_rock): added placeholder 'can_place_on' — REVIEW block list")
            }
        }

        // ice_spike → spike: needs state, can_place_on, can_replace
        if (featureType == "minecraft:ice_spike") {
            val config = result["config"]?.jsonObject
            if (config != null) {
                var newConfig = config
                if (!newConfig.containsKey("state")) {
                    val state = JsonObject(mapOf(
                        "type" to JsonPrimitive("minecraft:simple_state_provider"),
                        "state" to JsonObject(mapOf("Name" to JsonPrimitive("minecraft:ice")))
                    ))
                    newConfig = newConfig.mutate { put("state", state) }
                    report.change(path, "spike (ex-ice_spike): added placeholder 'state' — REVIEW block")
                }
                if (!newConfig.containsKey("can_place_on")) {
                    val canPlaceOn = JsonObject(mapOf(
                        "type" to JsonPrimitive("minecraft:matching_blocks"),
                        "blocks" to JsonArray(listOf(JsonPrimitive("minecraft:ice")))
                    ))
                    newConfig = newConfig.mutate { put("can_place_on", canPlaceOn) }
                    report.change(path, "spike: added placeholder 'can_place_on'")
                }
                if (!newConfig.containsKey("can_replace")) {
                    val canReplace = JsonObject(mapOf(
                        "type" to JsonPrimitive("minecraft:matching_blocks"),
                        "blocks" to JsonArray(listOf(JsonPrimitive("minecraft:air")))
                    ))
                    newConfig = newConfig.mutate { put("can_replace", canReplace) }
                    report.change(path, "spike: added placeholder 'can_replace'")
                }
                result = result.mutate { put("config", newConfig) }
            }
        }

        // noise_settings: initial_density_without_jaggedness → preliminary_surface_level (1.21.9)
        if (result.containsKey("initial_density_without_jaggedness")) {
            val v = result["initial_density_without_jaggedness"]!!
            result = result.mutate {
                remove("initial_density_without_jaggedness")
                put("preliminary_surface_level", v)
            }
            report.change(path, "Noise settings: initial_density_without_jaggedness → preliminary_surface_level")
        }

        return result
    }

    // ─── Item Modifiers ───────────────────────────────────────────────────────────

    private fun convertItemModifier(obj: JsonObject, path: String, report: ConversionReport): JsonObject {
        if (obj["function"]?.jsonPrimitive?.content == "minecraft:filtered") {
            if (obj.containsKey("modifier") && !obj.containsKey("on_pass")) {
                val newObj = obj.mutate {
                    put("on_pass", obj["modifier"]!!)
                    remove("modifier")
                }
                report.change(path, "Item modifier 'filtered': field 'modifier' renamed to 'on_pass'")
                return newObj
            }
        }
        return obj
    }
}
