import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
}

android {
    namespace = "com.dumese.qi.core.adblock"
}

abstract class CompileFilterRulesTask : DefaultTask() {
    @get:InputDirectory
    abstract val rulesDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun compile() {
        val target = outputDir.file("adblock/engine.bin").get().asFile
        target.parentFile.mkdirs()

        val compiled = linkedSetOf<String>()
        rulesDir.get().asFile.listFiles { f -> f.isFile && f.extension == "txt" }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                    for (raw in lines) {
                        val line = raw.trim()
                        if (line.isEmpty() || line.startsWith('!') || line.startsWith('[')) continue
                        if (line.contains("#?#") || line.contains("##+js") || line.contains("\$redirect") || line.contains("\$csp")) {
                            continue
                        }
                        compiled.add(line)
                    }
                }
            }

        DataOutputStream(target.outputStream().buffered()).use { dos ->
            dos.writeByte('Q'.code)
            dos.writeByte('I'.code)
            dos.writeByte('A'.code)
            dos.writeByte('B'.code)
            dos.writeInt(1)
            dos.writeInt(compiled.size)
            for (rule in compiled) {
                val bytes = rule.toByteArray(StandardCharsets.UTF_8)
                dos.writeInt(bytes.size)
                dos.write(bytes)
            }
        }
        logger.lifecycle("Compiled ${compiled.size} bundled adblock rules into ${target.name} (${target.length()} bytes)")
    }
}

val compileBundledFilterRules = tasks.register<CompileFilterRulesTask>("compileBundledFilterRules") {
    rulesDir.set(layout.projectDirectory.dir("rules"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            compileBundledFilterRules,
            CompileFilterRulesTask::outputDir,
        )
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.model)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
