import java.io.File

class ConversionReport {

    data class Entry(val level: Level, val file: String, val message: String)
    enum class Level { CHANGE, WARN, ERROR, NOTE }

    private val entries = mutableListOf<Entry>()
    private var changeCount = 0
    private var warnCount = 0
    private var errorCount = 0

    fun change(file: String, msg: String) {
        entries.add(Entry(Level.CHANGE, file, msg))
        changeCount++
        println("  [CHANGED] $file -- $msg")
    }

    fun warn(file: String, msg: String) {
        entries.add(Entry(Level.WARN, file, msg))
        warnCount++
        println("  [WARN]    $file -- $msg")
    }

    fun error(file: String, msg: String) {
        entries.add(Entry(Level.ERROR, file, msg))
        errorCount++
        println("  [ERROR]   $file -- $msg")
    }

    fun note(file: String, msg: String) {
        entries.add(Entry(Level.NOTE, file, msg))
        println("  [NOTE]    $file -- $msg")
    }

    fun writeTo(file: File) {
        val lines = mutableListOf<String>()
        lines.add("=".repeat(67))
        lines.add("  DATAPACK CONVERSION REPORT  --  1.20.4 -> 26.1.2")
        lines.add("=".repeat(67))
        lines.add("")
        lines.add("Summary: $changeCount changes applied, $warnCount items need manual review, $errorCount errors")
        lines.add("")

        val errors = entries.filter { it.level == Level.ERROR }
        if (errors.isNotEmpty()) {
            lines.add("--- ERRORS (must fix) " + "-".repeat(44))
            for (e in errors) {
                lines.add("  FILE: ${e.file}")
                lines.add("  ${e.message}")
                lines.add("")
            }
        }

        val warns = entries.filter { it.level == Level.WARN }
        if (warns.isNotEmpty()) {
            lines.add("--- MANUAL REVIEW REQUIRED " + "-".repeat(40))
            for (e in warns) {
                lines.add("  FILE: ${e.file}")
                lines.add("  ${e.message}")
                lines.add("")
            }
        }

        val changes = entries.filter { it.level == Level.CHANGE }
        if (changes.isNotEmpty()) {
            lines.add("--- AUTOMATIC CHANGES APPLIED " + "-".repeat(37))
            val grouped = changes.groupBy { it.file }
            for ((f, msgs) in grouped) {
                lines.add("  $f")
                for (m in msgs) lines.add("    * ${m.message}")
                lines.add("")
            }
        }

        val notes = entries.filter { it.level == Level.NOTE }
        if (notes.isNotEmpty()) {
            lines.add("--- NOTES " + "-".repeat(57))
            for (e in notes) lines.add("  ${e.file}: ${e.message}")
            lines.add("")
        }

        lines.add("--- KEY CHANGES OVERVIEW (1.20.4 -> 26.1.2) " + "-".repeat(22))
        lines.add("")
        lines.add("FOLDER RENAMES (1.21):")
        lines.add("  functions/   -> function/")
        lines.add("  loot_tables/ -> loot_table/")
        lines.add("  advancements/-> advancement/")
        lines.add("  recipes/     -> recipe/")
        lines.add("  predicates/  -> predicate/")
        lines.add("  structures/  -> structure/")
        lines.add("  tags/functions/ -> tags/function/")
        lines.add("")
        lines.add("PACK FORMAT:")
        lines.add("  Old: \"pack_format\": 26")
        lines.add("  New: \"min_format\": [101,1], \"max_format\": [101,1]")
        lines.add("")
        lines.add("COMMANDS (1.21.11 -- GAMERULE RENAMES):")
        lines.add("  All gamerules now have minecraft: prefix and snake_case names.")
        lines.add("  e.g. doDaylightCycle -> minecraft:advance_time")
        lines.add("       doMobSpawning   -> minecraft:spawn_mobs")
        lines.add("  INVERTED: disableElytraMovementCheck, disablePlayerMovementCheck, disableRaids")
        lines.add("")
        lines.add("COMMANDS (26.1 -- /time):")
        lines.add("  /time query daytime -> /time query minecraft:day")
        lines.add("  /time query day     -> /time query minecraft:day repetition")
        lines.add("  /time set/add now affects current dimension only.")
        lines.add("  Add 'of minecraft:overworld' if running from non-overworld context.")
        lines.add("")
        lines.add("ITEM NBT (1.20.5):")
        lines.add("  Item NBT tags -> data components.")
        lines.add("  e.g. give @p stick{CustomModelData:1}")
        lines.add("     -> give @p stick[custom_model_data={floats:[1.0f]}]")
        lines.add("  Use https://misode.github.io/nbt2components for complex conversions.")
        lines.add("")
        lines.add("TEXT COMPONENTS (1.21.5):")
        lines.add("  JSON strings -> SNBT format.")
        lines.add("  e.g. {\"text\":\"Hello\"} -> {text:'Hello'}")
        lines.add("")
        lines.add("ENTITY DATA (26.1):")
        lines.add("  villager.* slot -> mob.inventory.*")
        lines.add("  AngryAt -> angry_at")
        lines.add("  AngerTime removed -> anger_end_time (tick-based long)")
        lines.add("")
        lines.add("WORLDGEN (26.1):")
        lines.add("  forest_rock -> block_blob (needs can_place_on)")
        lines.add("  ice_spike   -> spike (needs state, can_place_on, can_replace)")
        lines.add("  flower / flower_no_bonemeal / random_patch feature types REMOVED")
        lines.add("")
        lines.add("WORLDGEN (1.21.11):")
        lines.add("  Biome/dimension fields -> Environment Attributes")
        lines.add("  See: https://minecraft.wiki/w/Environment_attribute")
        lines.add("")
        lines.add("STRUCTURES:")
        lines.add("  .nbt files copied as-is. Minecraft upgrades NBT on first load.")
        lines.add("")
        lines.add("MACROS:")
        lines.add("  Macro syntax unchanged. Review /time, /gamerule, and slot args")
        lines.add("  if they are passed as macro arguments.")
        lines.add("")
        lines.add("Generated by datapack-converter (1.20.4 -> 26.1.2)")

        file.writeText(lines.joinToString("\n"))

        println()
        println("Summary: $changeCount changes, $warnCount warnings, $errorCount errors")
        println("Full report: CONVERSION_REPORT.txt")
    }
}

