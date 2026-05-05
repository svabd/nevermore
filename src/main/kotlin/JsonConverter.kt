import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.collections.mapOf

object JsonConverter {

    fun convert(text: String, path: String, report: ConversionReport): String {
        // Strict JSON mode was added in 1.21.6 — validate and flag issues
        val root: JsonObject = try {
            Json.decodeFromString(text)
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

        return Json.encodeToString(result)
    }

    // ─── Recipes ─────────────────────────────────────────────────────────────────

    private fun convertRecipe(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        // 1.20.5: result.item → result.id
        val resultObj: JsonObject? = obj["result"]?.jsonObject
        if (resultObj != null && resultObj.containsKey("item") && !resultObj.containsKey("id")) {
            val item = resultObj["item"]
            resultObj.plus((Pair("id", item)))
            resultObj.minus("item")
            report.change(path, "Recipe result: 'item' field renamed to 'id'")
        }

        // 1.21: recipes → recipe folder (handled by path mapping), but also
        // flag trim material/pattern files — template_item has moved to recipe
        val type = obj["type"]?.toString()
        if (type == "minecraft:smithing_trim") {
            if (obj.containsKey("template") && obj["template"]?.jsonObject?.containsKey("item") == true) {
                report.warn(path, "REVIEW: Trim pattern template_item may need updating for 1.21.5+ format. Check smithing trim guide.")
            }
        }

        // 1.20.5: stonecutter result format
        if (type == "minecraft:stonecutting") {
            val r = obj["result"]?.jsonObject
            if (r != null && r.containsKey("item") && !r.containsKey("id")) {
                r.plus((Pair("id", r["item"])))
                r.minus("item")
                report.change(path, "Stonecutter recipe result.item → result.id")
            }
        }

        return obj
    }

    // ─── Loot Tables ─────────────────────────────────────────────────────────────

    private fun convertLootTable(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        obj["pools"]?.jsonArray?.forEach { pool ->
            val poolObj = pool.jsonObject
            poolObj["entries"]?.jsonArray?.forEach { entry ->
                val entryObj = JsonObject(entry.jsonObject)
                convertLootEntry(entryObj, path, report)
            }
            // Convert conditions
            convertConditionsArray(poolObj["conditions"]?.jsonArray, path, report)
        }

        return obj
    }

    private fun convertLootEntry(entry: JsonObject, path: String, report: ConversionReport) {
        // type: "minecraft:item" entries with NBT → component format

        convertConditionsArray(entry["conditions"]?.jsonArray, path, report)

        entry["functions"]?.jsonArray?.forEach { fn ->
            val fnObj = fn.jsonObject
            val fnType = fnObj["function"]?.toString()

            // set_nbt → set_components (1.20.5)
            if (fnType == "minecraft:set_nbt") {
                fnObj.plus((Pair("function", "minecraft:set_components")))
                fnObj.minus("tag")
                report.warn(
                    path,
                    "MANUAL: loot function 'set_nbt' renamed to 'set_components' and uses component format. " +
                            "Manual conversion of 'tag' field required."
                )
            }

            // set_attributes: format changed in 1.21
            if (fnType == "minecraft:set_attributes") {
                fnObj["modifiers"]?.jsonArray?.forEach { mod ->
                    val modObj = mod.jsonObject
                    // UUID → id
                    if (modObj.containsKey("uuid") && !modObj.containsKey("id")) {
                        val uuid = modObj["uuid"].toString()
                        modObj.plus((Pair("id", "converted:${uuid.replace("-", "_")}")))
                        modObj.minus("uuid")
                        report.change(path, "loot set_attributes: uuid → id (REVIEW: pick proper namespace:id)")
                    }
                    // name field removed
                    if (modObj.containsKey("name")) {
                        modObj.minus("name")
                        report.change(path, "loot set_attributes: removed deprecated 'name' field")
                    }
                    // operation values: 0→add_value, 1→add_multiplied_base, 2→add_multiplied_total
                    val op = modObj["operation"]?.toString()
                    val opMapped = when (op) {
                        "addition" -> "add_value"
                        "multiply_base" -> "add_multiplied_base"
                        "multiply_total" -> "add_multiplied_total"
                        else -> null
                    }
                    if (opMapped != null) {
                        modObj.plus((Pair("operation", opMapped)))
                        report.change(path, "loot set_attributes operation: $op → $opMapped")
                    }
                }
            }

            // damage_item → change_item_damage (1.21)
            if (fnType == "minecraft:damage_item") {
                fnObj.plus((Pair("function", "minecraft:change_item_damage")))
                report.change(path, "loot function damage_item → change_item_damage")
            }
        }
    }

    private fun convertConditionsArray(conditions: JsonArray?, path: String, report: ConversionReport) {
        conditions?.forEach { cond ->
            val condObj = cond.jsonObject
            val condType = condObj["condition"]?.toString()

            // entity_scores predicate changes
            if (condType == "minecraft:time_check") {
                if (!condObj.containsKey("clock")) {
                    condObj.plus((Pair("clock", "minecraft:overworld")))
                    report.change(path, "time_check predicate: added required 'clock' field = minecraft:overworld")
                }
            }

            // stepping_on: now only true if entity is on ground
            if (condType == "minecraft:entity_properties") {
                report.note(path, "REVIEW: stepping_on entity predicate now only evaluates true if entity is on ground (1.21+).")
            }
        }
    }

    // ─── Advancements ────────────────────────────────────────────────────────────

    private fun convertAdvancement(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        // 1.21.5: background field no longer has textures/ prefix and .png suffix
        val display = obj["display"]?.jsonObject
        if (display != null) {
            val bg = display["background"]?.toString()
            if (bg != null && bg.startsWith("textures/") && bg.endsWith(".png")) {
                val stripped = bg.removePrefix("textures/").removeSuffix(".png")
                display.plus((Pair("background", stripped)))
                report.change(path, "Advancement background: removed textures/ prefix and .png suffix → $stripped")
            }
        }

        // killed_by_crossbow → killed_by_arrow
        val criteria = obj["criteria"]?.jsonObject
        criteria?.toMap()?.forEach { (_, criterion) ->
            val cObj = criterion.jsonObject
            if (cObj["trigger"]?.toString() == "minecraft:killed_by_crossbow") {
                cObj.plus((Pair("trigger", "minecraft:killed_by_arrow")))
                report.change(path, "Advancement trigger killed_by_crossbow → killed_by_arrow")
            }
        }

        return obj
    }

    // ─── Dimension Types ─────────────────────────────────────────────────────────

    private fun convertDimensionType(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        // 26.1: has_ender_dragon_fight is now required
        if (!obj.containsKey("has_ender_dragon_fight")) {
            obj.plus((Pair("has_ender_dragon_fight", false)))
            report.change(path, "DimensionType: added required 'has_ender_dragon_fight' = false")
        }

        // 26.1: default_clock field — add for custom dimensions
        if (!obj.containsKey("default_clock")) {
            obj.plus((Pair("default_clock", "minecraft:overworld")))
            report.change(path, "DimensionType: added 'default_clock' = minecraft:overworld (review if custom time behaviour needed)")
        }

        // 1.21.11: many biome/dimension fields moved to Environment Attributes
        val envAttrFields = listOf(
            "ambient_light", "fog_color", "water_color", "water_fog_color",
            "sky_color", "grass_color_modifier", "effects"
        )
        val movedFields = envAttrFields.filter { obj.containsKey(it) }
        if (movedFields.isNotEmpty()) {
            report.warn(
                path,
                "MANUAL REVIEW: Fields ${movedFields.joinToString()} may have moved to Environment Attributes in 1.21.11. " +
                        "See https://minecraft.wiki/w/Environment_attribute"
            )
        }

        return obj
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

        // Rename references within values array
        var values = obj["values"]?.jsonArray
        for (i in 0 until (values?.size ?: 0)) {
            val v = values?.get(i)
            try {
            if (v?.jsonPrimitive != null) {
                val str = v.toString()
                val blockRenamed = blockTagRenames[str]
                val itemRenamed = itemTagRenames[str]
                val renamed = blockRenamed ?: itemRenamed
                if (renamed != null) {
                    val temp = values.toList().toMutableList()
                    temp[i] = JsonPrimitive(renamed)
                    values = JsonArray(temp)
                    report.change(path, "Tag value renamed: $str → $renamed")
                }
                // dirt → substrate_overworld flag
                if (str == "#minecraft:dirt") {
                    report.warn(path, "REVIEW: #minecraft:dirt tag was split in 26.1. Use #minecraft:substrate_overworld for previous behaviour. Entry: $str")
                }
                // dyeable removed
                if (str.contains("#minecraft:dyeable") || str.contains("dyeable")) {
                    report.warn(path, "REVIEW: #dyeable item tag removed in 26.1 — now controlled by crafting_dye recipe type.")
                }
            }
            }catch (e: Exception) {}
        }

        return obj
    }

    // ─── Predicates ──────────────────────────────────────────────────────────────

    private fun convertPredicate(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        // time_check needs clock field
        if (obj["condition"]?.toString() == "minecraft:time_check") {
            if (!obj.containsKey("clock")) {
                obj.plus((Pair("clock", "minecraft:overworld")))
                report.change(path, "time_check predicate: added required 'clock' = minecraft:overworld")
            }
        }

        // Entity sub-predicates that were removed in 1.21 (replaced by components predicate)
        val removedSubPredicates = listOf("axolotl", "fox", "mooshroom", "rabbit", "horse",
            "llama", "villager", "parrot", "salmon", "tropical_fish", "painting",
            "cat", "frog", "wolf", "pig")
        var entityType: JsonObject?
        val temp = try {
            obj["entity"]?.jsonObject?.get("type_specific")?.jsonObject?.get("type")?.toString()?.removePrefix("minecraft:")
        }catch (e: Exception) {
            null
        }
        entityType = if (temp != null) {
            Json.decodeFromString(temp)
        }else{
            null
        }
        if (entityType != null && removedSubPredicates.contains(entityType.toString())) {
            report.warn(
                path,
                "REVIEW: Entity sub-predicate for '$entityType' was removed in 1.21. " +
                        "Use 'components' predicate + variant entity components instead."
            )
        }

        return obj
    }

    // ─── Worldgen ────────────────────────────────────────────────────────────────

    private val featureRenames = mapOf(
        "minecraft:forest_rock" to "minecraft:block_blob",
        "minecraft:ice_spike" to "minecraft:spike",
        "minecraft:huge_red_mushroom" to "minecraft:huge_red_mushroom",
        "minecraft:huge_brown_mushroom" to "minecraft:huge_brown_mushroom",
    )

    private val removedFeatureTypes = setOf(
        "minecraft:flower",
        "minecraft:flower_no_bonemeal",
        "minecraft:random_patch",
    )

    private fun convertWorldgen(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        val featureType = obj["type"]?.toString()

        // Feature type renames (26.1)
        val renamed = featureRenames[featureType]
        if (renamed != null && renamed != featureType) {
            obj.plus((Pair("type", renamed)))
            report.change(path, "Worldgen feature type: $featureType → $renamed")
        }

        // Removed feature types
        if (featureType in removedFeatureTypes) {
            report.warn(
                path,
                "MANUAL REQUIRED: Feature type '$featureType' was removed in 26.1. " +
                        "Replace with 'count' + 'random_offset' placement modifier sequence."
            )
        }

        // forest_rock → block_blob: needs new can_place_on field
        if (featureType == "minecraft:forest_rock") {
            val config = obj["config"]?.jsonObject
            if (config != null && !config.containsKey("can_place_on")) {
                config.plus((Pair("can_place_on", JsonObject(mapOf()).apply {
                    plus((Pair("type", "minecraft:matching_blocks")))
                    plus((Pair("blocks", JsonArray(listOf()).apply { plus("minecraft:grass_block") })))
                })))
                report.change(path, "block_blob (ex-forest_rock): added placeholder 'can_place_on' — REVIEW block list")
            }
        }

        // ice_spike → spike: needs state, can_place_on, can_replace
        if (featureType == "minecraft:ice_spike") {
            val config = obj["config"]?.jsonObject
            if (config != null) {
                if (!config.containsKey("state")) {
                    config.plus((Pair("state", JsonObject(mapOf()).apply {
                        plus((Pair("type", "minecraft:simple_state_provider")))
                        plus((Pair("state", JsonObject(mapOf()).apply { plus((Pair("Name", "minecraft:ice"))) })))
                    })))
                    report.change(path, "spike (ex-ice_spike): added placeholder 'state' — REVIEW block")
                }
                if (!config.containsKey("can_place_on")) {
                    config.plus((Pair("can_place_on", JsonObject(mapOf()).apply {
                        plus((Pair("type", "minecraft:matching_blocks")))
                        plus((Pair("blocks", JsonArray(listOf()).apply { plus("minecraft:ice") })))
                    })))
                    report.change(path, "spike: added placeholder 'can_place_on'")
                }
                if (!config.containsKey("can_replace")) {
                    config.plus((Pair("can_replace", JsonObject(mapOf()).apply {
                        plus((Pair("type", "minecraft:matching_blocks")))
                        plus((Pair("blocks", JsonArray(listOf()).apply { plus("minecraft:air") }.jsonObject)))
                    })))
                    report.change(path, "spike: added placeholder 'can_replace'")
                }
            }
        }

        // noise_settings: initial_density_without_jaggedness → preliminary_surface_level (1.21.9)
        if (obj.containsKey("initial_density_without_jaggedness")) {
            val v = obj["initial_density_without_jaggedness"]
            obj.minus("initial_density_without_jaggedness")
            obj.plus((Pair("preliminary_surface_level", v)))
            report.change(path, "Noise settings: initial_density_without_jaggedness → preliminary_surface_level")
        }

        return obj
    }

    // ─── Item Modifiers ───────────────────────────────────────────────────────────

    private fun convertItemModifier(obj: JsonObject, path: String, report: ConversionReport): JsonObject {

        // 1.21.11: filtered modifier: modifier → on_pass
        if (obj["function"]?.toString() == "minecraft:filtered") {
            if (obj.containsKey("modifier") && !obj.containsKey("on_pass")) {
                obj.plus((Pair("on_pass", obj["modifier"])))
                obj.minus("modifier")
                report.change(path, "Item modifier 'filtered': field 'modifier' renamed to 'on_pass'")
            }
        }

        return obj
    }
}