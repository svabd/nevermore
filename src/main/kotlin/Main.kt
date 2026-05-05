
import com.datapackconverter.DatapackConverter
import java.io.File

fun main(args: Array<String>) {
    println("╔══════════════════════════════════════════════════════╗")
    println("║   Minecraft Datapack Converter  1.20.4  →  26.1.2   ║")
    println("╚══════════════════════════════════════════════════════╝")
    println()

    if (args.isEmpty()) {
        println("Usage: datapack-converter <input> [output]")
        println("  input:  path to datapack folder or .zip file")
        println("  output: (optional) path for the converted output")
        println()
        println("Example: datapack-converter my_pack.zip my_pack_26.1.zip")
        return
    }

    val input = File(args[0])
    if (!input.exists()) {
        println("ERROR: Input '${input.path}' does not exist.")
        return
    }

    val outputPath = if (args.size > 1) args[1] else deriveOutputPath(input)
    val output = File(outputPath)

    println("Input:  ${input.absolutePath}")
    println("Output: ${output.absolutePath}")
    println()

    try {
        val converter = DatapackConverter()
        converter.convert(input, output)
        println()
        println("✓ Conversion complete!")
        println()
        println("IMPORTANT — Manual review required:")
        println("  • Function macros: syntax is unchanged but /time commands")
        println("    now need 'of minecraft:overworld' if run outside the overworld.")
        println("  • Worldgen features: forest_rock→block_blob, ice_spike→spike,")
        println("    flower/flower_no_bonemeal/random_patch types removed.")
        println("  • Biome/dimension files: environment attributes replaced many fields.")
        println("    See: https://minecraft.wiki/w/Environment_attribute")
        println("  • Gamerule names changed in 1.21.11 — check /gamerule calls in functions.")
        println("  • NBT in commands: converted to components but verify complex tags.")
        println("  • See CONVERSION_REPORT.txt inside the output for full details.")
    } catch (e: Exception) {
        println()
        println("ERROR during conversion: ${e.message}")
        e.printStackTrace()
    }
}

fun deriveOutputPath(input: File): String {
    val name = input.nameWithoutExtension
    val ext = if (input.extension == "zip") ".zip" else ""
    return "${name}_26.1${ext}"
}