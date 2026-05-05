package com.datapackconverter

import ConversionReport
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class DatapackConverter {

    private val report = ConversionReport()

    fun convert(input: File, output: File) {
        val isZip = input.extension.equals("zip", ignoreCase = true)

        // Extract or reference input as a temp working dir
        val workDir: File
        val cleanupWork: Boolean

        if (isZip) {
            workDir = createTempDir("datapack_convert_")
            cleanupWork = true
            println("Extracting zip...")
            extractZip(input, workDir)
        } else {
            workDir = input
            cleanupWork = false
        }

        println("Scanning datapack structure...")
        validateDatapack(workDir)

        val outDir = createTempDir("datapack_out_")
        try {
            println("Converting...")
            convertDirectory(workDir, outDir)

            // Write conversion report
            report.writeTo(File(outDir, "CONVERSION_REPORT.txt"))

            // Package output
            if (output.extension.equals("zip", ignoreCase = true)) {
                println("Packaging output zip...")
                packZip(outDir, output)
            } else {
                output.deleteRecursively()
                outDir.copyRecursively(output, overwrite = true)
            }
        } finally {
            outDir.deleteRecursively()
            if (cleanupWork) workDir.deleteRecursively()
        }
    }

    private fun validateDatapack(dir: File) {
        val mcmeta = File(dir, "pack.mcmeta")
        if (!mcmeta.exists()) {
            println("WARNING: No pack.mcmeta found — may not be a valid datapack root.")
            report.warn(
                msg = "No pack.mcmeta found at root.",
                file = "C:/dev/svabd/untitled/src/main/resources/out.txt"
            )
        }
        val dataDir = File(dir, "data")
        if (!dataDir.exists()) {
            println("WARNING: No 'data' folder found.")
            report.warn(
                msg = "No 'data' directory found.",
                file = "C:/dev/svabd/untitled/src/main/resources/out.txt"
            )
        }
    }

    private fun convertDirectory(source: File, dest: File) {
        dest.mkdirs()
        source.walkTopDown().forEach { file ->
            val relative = file.relativeTo(source)
            val relPath = relative.path

            if (file.isDirectory) {
                File(dest, relPath).mkdirs()
                return@forEach
            }

            val destFile = File(dest, mapFilePath(relPath, report))

            destFile.parentFile.mkdirs()

            when {
                relPath == "pack.mcmeta" -> {
                    val converted = PackMetaConverter.convert(file.readText(), report)
                    destFile.writeText(converted)
                }
                relPath.endsWith(".mcfunction") -> {
                    val converted = FunctionConverter.convert(file.readText(), relPath, report)
                    destFile.writeText(converted)
                }
                relPath.endsWith(".json") -> {
                    val converted = JsonConverter.convert(file.readText(), relPath, report)
                    destFile.writeText(converted)
                }
                relPath.endsWith(".nbt") -> {
                    // NBT (structure) files: copy as-is; structure format is handled by Minecraft's upgrader
                    file.copyTo(destFile, overwrite = true)
                    report.note(relPath, "Structure NBT copied — Minecraft will upgrade NBT format on first load.")
                }
                else -> {
                    file.copyTo(destFile, overwrite = true)
                }
            }
        }
    }

    /**
     * Rewrites folder paths for the plural→singular rename that happened in 1.21.
     * Also handles the tags subfolder renames.
     */
    private fun mapFilePath(originalPath: String, report: ConversionReport): String {
        // Normalise separators
        var path = originalPath.replace('\\', '/')

        // Folder renames (plural → singular), scoped to data/<namespace>/
        // Pattern: data/<ns>/<oldFolder>/...
        val folderRenames = mapOf(
            "/functions/" to "/function/",
            "/loot_tables/" to "/loot_table/",
            "/advancements/" to "/advancement/",
            "/recipes/" to "/recipe/",
            "/predicates/" to "/predicate/",
            "/item_modifiers/" to "/item_modifier/",
            "/structures/" to "/structure/",
            // tags sub-folder renames
            "/tags/functions/" to "/tags/function/",
            "/tags/game_events/" to "/tags/game_event/"
        )

        var renamed = false
        for ((old, new) in folderRenames) {
            if (path.contains(old)) {
                path = path.replace(old, new)
                if (!renamed) {
                    report.change(originalPath, "Folder rename: '${old.trim('/')}' → '${new.trim('/')}'")
                    renamed = true
                }
            }
        }

        return path
    }

    private fun extractZip(zip: File, dest: File) {
        ZipFile(zip).use { zf ->
            zf.entries().asSequence().forEach { entry ->
                val outFile = File(dest, entry.name)
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile.mkdirs()
                    zf.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
    }

    private fun packZip(sourceDir: File, destZip: File) {
        destZip.parentFile?.mkdirs()
        ZipOutputStream(destZip.outputStream().buffered()).use { zos ->
            sourceDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val entryName = file.relativeTo(sourceDir).path.replace('\\', '/')
                    zos.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }


    private fun createTempDir(prefix: String): File {
        return kotlin.io.createTempDir(prefix)
    }
}