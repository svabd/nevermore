package com.datapackconverter

import ConversionReport

object FunctionConverter {

    fun convert(text: String, path: String, report: ConversionReport): String {
        val lines = text.lines()
        val converted = lines.map { line -> convertLine(line, path, report) }
        return converted.joinToString("\n")
    }

    private fun convertLine(line: String, path: String, report: ConversionReport): String {
        // Skip comments and blank lines
        if (line.trimStart().startsWith("#") || line.isBlank()) return line

        var result = line

        result = fixTimeCommands(result, path, report)
        result = fixGamerules(result, path, report)
        result = fixAttributeCommands(result, path, report)
        result = fixScoreboardObjectives(result, path, report)
        result = fixItemNbt(result, path, report)
        result = fixEntityNbt(result, path, report)
        result = fixRecipeCommands(result, path, report)
        result = fixKilledByCrossbowAdvancement(result, path, report)
        result = fixChain(result, path, report)
        result = fixVillagerSlots(result, path, report)
        result = fixWorldborderCommand(result, path, report)
        result = fixSpawnpointCommand(result, path, report)

        return result
    }

    // ─── /time ──────────────────────────────────────────────────────────────────

    private val TIME_QUERY_DAYTIME = Regex("""/time\s+query\s+daytime""")
    private val TIME_QUERY_DAY = Regex("""/time\s+query\s+day\b""")
    // time set/add without "of <dim>" — warn only, can't auto-fix context
    private val TIME_SET_ADD = Regex("""^\s*(time\s+(set|add)\b)""", RegexOption.IGNORE_CASE)

    private fun fixTimeCommands(line: String, path: String, report: ConversionReport): String {
        var result = line

        if (TIME_QUERY_DAYTIME.containsMatchIn(result)) {
            result = result.replace(TIME_QUERY_DAYTIME, "/time query minecraft:day")
            report.change(path, "time query daytime → time query minecraft:day")
        }
        if (TIME_QUERY_DAY.containsMatchIn(result)) {
            result = result.replace(TIME_QUERY_DAY, "/time query minecraft:day repetition")
            report.change(path, "time query day → time query minecraft:day repetition")
        }
        // time set/add: only auto-fix simple named values; flag the rest for review
        if (TIME_SET_ADD.containsMatchIn(result)) {
            report.warn(
                path,
                "REVIEW: '/time set/add' now affects current dimension only. " +
                        "If this runs outside the overworld, append 'of minecraft:overworld'. Line: $line"
            )
        }

        return result
    }

    // ─── Gamerules (1.21.11 rename) ─────────────────────────────────────────────

    private val gameruleRenames = mapOf(
        "disableElytraMovementCheck" to "minecraft:elytra_movement_check",   // value inverted!
        "disablePlayerMovementCheck" to "minecraft:player_movement_check",   // value inverted!
        "disableRaids" to "minecraft:raids",                                  // value inverted!
        "command_modification_block_limit" to "minecraft:max_block_modifications",
        "doDaylightCycle" to "minecraft:advance_time",
        "doMobLoot" to "minecraft:mob_drops",
        "announceAdvancements" to "minecraft:show_advancement_messages",
        "commandBlocksEnabled" to "minecraft:command_blocks_work",
        "doEntityDrops" to "minecraft:entity_drops",
        "doImmediateRespawn" to "minecraft:immediate_respawn",
        "doInsomnia" to "minecraft:spawn_phantoms",
        "doLimitedCrafting" to "minecraft:limited_crafting",
        "doMobSpawning" to "minecraft:spawn_mobs",
        "doPatrolSpawning" to "minecraft:spawn_patrols",
        "doTileDrops" to "minecraft:block_drops",
        "doTraderSpawning" to "minecraft:spawn_wandering_traders",
        "doVinesSpread" to "minecraft:spread_vines",
        "doWardenSpawning" to "minecraft:spawn_wardens",
        "doWeatherCycle" to "minecraft:advance_weather",
        "maxCommandChainLength" to "minecraft:max_command_sequence_length",
        "maxCommandForkCount" to "minecraft:max_command_forks",
        "naturalRegeneration" to "minecraft:natural_health_regeneration",
        "snowAccumulationHeight" to "minecraft:max_snow_accumulation_height",
        "spawnRadius" to "minecraft:respawn_radius",
        "spawnerBlocksEnabled" to "minecraft:spawner_blocks_work",
        "spawnChunkRadius" to null,  // removed
        "doFireTick" to null,        // replaced by fire_spread_radius_around_player
        "allowFireTicksAwayFromPlayer" to null,
    )

    // Also handle camelCase → snake_case for remaining vanilla rules
    private val camelToSnakeRules = listOf(
        "keepInventory", "mobGriefing", "randomTickSpeed", "sendCommandFeedback",
        "showDeathMessages", "reducedDebugInfo", "spectatorsGenerateChunks",
        "logAdminCommands", "maxEntityCramming", "playersSleepingPercentage",
        "universalAnger", "forgiveDeadPlayers", "blockExplosionDropDecay",
        "mobExplosionDropDecay", "tntExplosionDropDecay", "waterSourceConversion",
        "lavaSourceConversion", "globalSoundEvents", "playersNetherPortalDefaultDelay",
        "playersNetherPortalCreativeDelay", "spawnChunkRadius"
    )

    private fun fixGamerules(line: String, path: String, report: ConversionReport): String {
        var result = line
        for ((old, new) in gameruleRenames) {
            val pattern = Regex("""\bgamerule\s+${Regex.escape(old)}\b""")
            if (pattern.containsMatchIn(result)) {
                if (new == null) {
                    report.warn(
                        path,
                        "REMOVED gamerule '$old' — no direct replacement. Manual fix required. Line: $line"
                    )
                } else {
                    val invertNote = if (old.startsWith("disable")) " NOTE: boolean value is inverted!" else ""
                    result = result.replace(pattern, "gamerule $new")
                    report.change(path, "gamerule $old → gamerule $new$invertNote")
                }
            }
        }
        // camelCase rules get the minecraft: prefix and snake_case (best-effort)
        for (rule in camelToSnakeRules) {
            val pattern = Regex("""\bgamerule\s+${Regex.escape(rule)}\b""")
            if (pattern.containsMatchIn(result) && !gameruleRenames.containsKey(rule)) {
                val snake = "minecraft:" + camelToSnake(rule)
                result = result.replace(pattern, "gamerule $snake")
                report.change(path, "gamerule $rule → gamerule $snake")
            }
        }
        return result
    }

    private fun camelToSnake(str: String): String =
        str.replace(Regex("([A-Z])")) { "_${it.value.lowercase()}" }

    // ─── Attribute command ───────────────────────────────────────────────────────

    // 1.21: attribute modifier add <uuid> <name> → attribute modifier add <namespace:id>
    private val ATTR_MODIFIER_UUID =
        Regex("""(attribute\s+\S+\s+modifier\s+(?:add|remove|value\s+get))\s+([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})""",
            RegexOption.IGNORE_CASE)

    private fun fixAttributeCommands(line: String, path: String, report: ConversionReport): String {
        if (!ATTR_MODIFIER_UUID.containsMatchIn(line)) return line
        val result = ATTR_MODIFIER_UUID.replace(line) { mr ->
            val cmd = mr.groupValues[1]
            val uuid = mr.groupValues[2]
            // Convert UUID to a namespaced id — use pack namespace placeholder
            val nsId = "converted:${uuid.replace("-", "_")}"
            "$cmd $nsId"
        }
        report.change(path, "attribute modifier UUID → namespaced id (REVIEW: pick a proper namespace:id). Line: $line")
        return result
    }

    // ─── Scoreboard objectives ───────────────────────────────────────────────────

    private val STAT_RENAMES = mapOf(
        "minecraft.killed_by:minecraft.skeleton" to "minecraft.killed_by:minecraft.skeleton", // unchanged example
        "minecraft:custom:minecraft.time_since_death" to "minecraft:custom:minecraft.time_since_death"
    )

    private fun fixScoreboardObjectives(line: String, path: String, report: ConversionReport): String {
        // No automated renames needed for 1.20.4→26.1 in objectives,
        // but flag use of deprecated stat names if found
        if (line.contains("minecraft.killed_by_crossbow")) {
            val result = line.replace("minecraft.killed_by_crossbow", "minecraft.killed_by_arrow")
            report.change(path, "killed_by_crossbow → killed_by_arrow stat")
            return result
        }
        return line
    }

    // ─── Item NBT → Components ───────────────────────────────────────────────────

    // This covers the big 1.20.5 change: item NBT → component syntax
    // We handle the most common patterns. Complex NBT must be reviewed manually.

    private val GIVE_NBT = Regex("""(give\s+\S+\s+\S+)\{(.+?)\}""")
    private val ITEM_CMD_NBT = Regex("""(item\s+\S+\s+\S+\s+with\s+\S+)\{(.+?)\}""")

    private fun fixItemNbt(line: String, path: String, report: ConversionReport): String {
        var result = line

        // Simple well-known tag → component conversions
        val commonConversions = listOf(
            // CustomModelData:{floats:[N]} in 1.21.4+; in 1.20.4 it was just an int
            Regex("""\{CustomModelData:(\d+)\}""") to { mr: MatchResult ->
                "[custom_model_data={floats:[${mr.groupValues[1]}.0f]}]"
            },
            // display name
            Regex("""\{display:\{Name:'(.+?)'\}\}""") to { mr: MatchResult ->
                "[custom_name='${mr.groupValues[1]}']"
            },
            Regex("""\{display:\{Name:"(.+?)"\}\}""") to { mr: MatchResult ->
                "[custom_name='${mr.groupValues[1]}']"
            },
            // Unbreakable
            Regex("""\{Unbreakable:1b?\}""") to { _: MatchResult -> "[unbreakable={}]" },
            Regex("""\{Unbreakable:true\}""") to { _: MatchResult -> "[unbreakable={}]" },
            // Enchantments (simple)
            Regex("""\{Enchantments:\[.*?\]\}""") to { mr: MatchResult ->
                // Can't auto-convert complex enchantment lists; flag
                mr.value // leave unchanged, will be flagged below
            },
        )

        var changed = false
        for ((pattern, transform) in commonConversions) {
            if (pattern.containsMatchIn(result)) {
                val before = result
                result = pattern.replace(result) { transform(it) }
                if (result != before) changed = true
            }
        }

        // Flag any remaining raw NBT on item commands for manual review
        if (GIVE_NBT.containsMatchIn(result) || ITEM_CMD_NBT.containsMatchIn(result) ||
            Regex("""\{[A-Za-z]""").containsMatchIn(result) && line.contains(Regex("""^\s*(give|item)\b"""))) {
            report.warn(
                path,
                "MANUAL REVIEW: Item command may still have raw NBT tags that need converting to components. " +
                        "Use https://misode.github.io/nbt2components to convert. Line: $line"
            )
        }

        if (changed) report.change(path, "Converted some item NBT tags to component syntax")
        return result
    }

    // ─── Entity NBT in commands ──────────────────────────────────────────────────

    private val ENTITY_NBT_RENAMES = mapOf(
        "AngryAt" to "angry_at",
        "AngerTime" to null,        // removed — replaced by anger_end_time (long, tick-based)
        "LifeTicks" to "life_ticks",
        "FallDistance" to "fall_distance",
    )

    private fun fixEntityNbt(line: String, path: String, report: ConversionReport): String {
        var result = line
        for ((old, new) in ENTITY_NBT_RENAMES) {
            if (result.contains(old)) {
                if (new == null) {
                    report.warn(path, "REMOVED entity NBT field '$old' — use 'anger_end_time' (tick timestamp) instead. Line: $line")
                } else {
                    result = result.replace(old, new)
                    report.change(path, "Entity NBT: $old → $new")
                }
            }
        }
        // Text component format: JSON → SNBT (1.21.5)
        // We flag it rather than auto-convert because the transformation is complex
        if (result.contains(Regex(""""text":\s*"[^"]+"""")) &&
            (result.contains("custom_name") || result.contains("Name:") || result.contains("tellraw") || result.contains("title"))) {
            report.warn(
                path,
                "REVIEW: Text components changed from JSON strings to SNBT in 1.21.5. " +
                        "e.g. '{\"text\":\"Hello\"}' → '{text:\"Hello\"}'. Line: $line"
            )
        }
        return result
    }

    // ─── Recipe commands ─────────────────────────────────────────────────────────

    private val RECIPE_RENAMES = mapOf(
        "chiseled_stone_bricks_stone_from_stonecutting" to "chiseled_stone_bricks_from_stone_stonecutting",
        "end_stone_brick_slab_from_end_stone_brick_stonecutting" to "end_stone_brick_slab_from_end_stone_bricks_stonecutting",
        "end_stone_brick_stairs_from_end_stone_brick_stonecutting" to "end_stone_brick_stairs_from_end_stone_bricks_stonecutting",
        "end_stone_brick_wall_from_end_stone_brick_stonecutting" to "end_stone_brick_wall_from_end_stone_bricks_stonecutting",
        "mossy_stone_brick_slab_from_mossy_stone_brick_stonecutting" to "mossy_stone_brick_slab_from_mossy_stone_bricks_stonecutting",
        "mossy_stone_brick_stairs_from_mossy_stone_brick_stonecutting" to "mossy_stone_brick_stairs_from_mossy_stone_bricks_stonecutting",
        "mossy_stone_brick_wall_from_mossy_stone_brick_stonecutting" to "mossy_stone_brick_wall_from_mossy_stone_bricks_stonecutting",
        "prismarine_brick_slab_from_prismarine_stonecutting" to "prismarine_brick_slab_from_prismarine_bricks_stonecutting",
        "prismarine_brick_stairs_from_prismarine_stonecutting" to "prismarine_brick_stairs_from_prismarine_bricks_stonecutting",
        "quartz_slab_from_stonecutting" to "quartz_slab_from_quartz_block_stonecutting",
        "stone_brick_walls_from_stone_stonecutting" to "stone_brick_wall_from_stone_stonecutting",
    )

    private fun fixRecipeCommands(line: String, path: String, report: ConversionReport): String {
        var result = line
        for ((old, new) in RECIPE_RENAMES) {
            if (result.contains(old)) {
                result = result.replace(old, new)
                report.change(path, "Recipe name: $old → $new")
            }
        }
        return result
    }

    // ─── killed_by_crossbow advancement ─────────────────────────────────────────

    private fun fixKilledByCrossbowAdvancement(line: String, path: String, report: ConversionReport): String {
        if (!line.contains("killed_by_crossbow")) return line
        val result = line.replace("killed_by_crossbow", "killed_by_arrow")
        report.change(path, "Advancement trigger killed_by_crossbow → killed_by_arrow")
        return result
    }

    // ─── minecraft:chain → minecraft:iron_chain (1.21.9) ────────────────────────

    private fun fixChain(line: String, path: String, report: ConversionReport): String {
        if (!line.contains("minecraft:chain")) return line
        // Only rename the item/block, not tag references that happen to contain "chain"
        val result = line.replace(Regex("""minecraft:chain\b"""), "minecraft:iron_chain")
        if (result != line) report.change(path, "minecraft:chain → minecraft:iron_chain")
        return result
    }

    // ─── villager.* → mob.inventory.* (26.1) ────────────────────────────────────

    private fun fixVillagerSlots(line: String, path: String, report: ConversionReport): String {
        if (!line.contains("villager.")) return line
        val result = line.replace(Regex("""villager\.(\S+)""")) { "mob.inventory.${it.groupValues[1]}" }
        if (result != line) report.change(path, "villager.* slot → mob.inventory.*")
        return result
    }

    // ─── /worldborder (1.21.11: now in ticks, not seconds) ──────────────────────

    private val WORLDBORDER_SET = Regex("""\bworldborder\s+set\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""")
    private val WORLDBORDER_ADD = Regex("""\bworldborder\s+add\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)""")

    private fun fixWorldborderCommand(line: String, path: String, report: ConversionReport): String {
        if (!line.contains("worldborder")) return line
        var result = line
        // Append 's' suffix to time argument to preserve seconds behaviour
        result = WORLDBORDER_SET.replace(result) { mr ->
            val size = mr.groupValues[1]
            val time = mr.groupValues[2]
            "worldborder set $size ${time}s"
        }
        result = WORLDBORDER_ADD.replace(result) { mr ->
            val size = mr.groupValues[1]
            val time = mr.groupValues[2]
            "worldborder add $size ${time}s"
        }
        if (result != line) report.change(path, "worldborder set/add: appended 's' suffix to time (now ticks by default)")
        return result
    }

    // ─── /spawnpoint & /setworldspawn (1.21.9: requires pitch if yaw specified) ─

    private fun fixSpawnpointCommand(line: String, path: String, report: ConversionReport): String {
        // Just flag: can't reliably auto-add the 0 pitch without parsing coordinates
        if (line.contains(Regex("""\b(spawnpoint|setworldspawn)\b"""))) {
            report.warn(
                path,
                "REVIEW: 'spawnpoint'/'setworldspawn' now require a pitch argument if yaw is specified. " +
                        "Add '0' after the yaw if needed. Line: $line"
            )
        }
        return line
    }
}