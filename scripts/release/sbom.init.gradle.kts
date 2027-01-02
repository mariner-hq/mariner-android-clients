import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

fun ComponentIdentifier.coordinate(): String =
    when (this) {
        is ModuleComponentIdentifier -> "$group:$module:$version"
        is ProjectComponentIdentifier -> projectPath
        else -> error("Unsupported release dependency: $displayName")
    }

gradle.beforeProject {
    val variants =
        when (path) {
            ":app-mobile" -> listOf("release")
            ":app-tv" -> listOf("playstoreRelease", "amazonRelease")
            else -> emptyList()
        }
    if (variants.isNotEmpty()) {
        val destination = providers.gradleProperty("mariner.sbomDir")
        val versionName = providers.gradleProperty("mariner.versionName")
        val classpaths = configurations
        tasks.register("exportReleaseGraphs") {
            doLast {
                for (variant in variants) {
                    val configuration = classpaths.getByName("${variant}RuntimeClasspath")
                    val graph = configuration.incoming.resolutionResult
                    val output = File(destination.get(), configuration.name)
                    output.bufferedWriter().use { writer ->
                        writer.appendLine("${graph.rootComponent.get().id.coordinate()}\t${versionName.get()}")
                        for (component in graph.allComponents) {
                            writer.append(component.id.coordinate())
                            for (edge in component.dependencies) {
                                if (edge is UnresolvedDependencyResult) throw edge.failure
                                // Constraints influence selected versions without introducing dependencies.
                                if (!edge.isConstraint) {
                                    val target = (edge as ResolvedDependencyResult).selected
                                    writer.append("\t").append(target.id.coordinate())
                                }
                            }
                            writer.appendLine()
                        }
                    }
                }
            }
        }
    }
}
