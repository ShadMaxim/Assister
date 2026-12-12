package app.assister.core.konsist.parser

import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtPsiFactory

internal data class KotlinCallStyleViolation(
    val line: Int,
    val message: String,
)

/**
 * PSI-based inspection so commas in nested expressions, strings and lambdas are handled structurally.
 *
 * Аргументы, попадающие в `vararg`-параметр, нельзя передать по имени, а PSI без резолва не знает, какой параметр
 * vararg. Поэтому функции с vararg перечислены явно в [varargFunctions]: у них неименованные аргументы в скобках
 * разрешены, но каждый аргумент по-прежнему начинается с новой строки, а остальные аргументы (например, завершающая
 * лямбда `content` у `CompositionLocalProvider`) должны быть именованными.
 */
internal object KotlinCallStyleAnalyzer {
    /** Функции, чьи позиционные аргументы в скобках попадают в vararg-параметр. */
    val varargFunctions: Set<String> = setOf(
        "listOf",
        "listOfNotNull",
        "mutableListOf",
        "arrayListOf",
        "persistentListOf",
        "setOf",
        "mutableSetOf",
        "persistentSetOf",
        "mapOf",
        "mutableMapOf",
        "persistentMapOf",
        "arrayOf",
        "ProcessBuilder",
        "CompositionLocalProvider",
    )

    @OptIn(org.jetbrains.kotlin.CoreEnvironmentDeprecation::class, CompilerConfiguration.Internals::class)
    fun inspect(source: String): List<KotlinCallStyleViolation> {
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.createForProduction(
                disposable,
                CompilerConfiguration.create(),
                EnvironmentConfigFiles.JVM_CONFIG_FILES,
            )
            val file = KtPsiFactory(environment.project, markGenerated = false).createFile(source)
            return buildList {
                file.accept(object : org.jetbrains.kotlin.psi.KtTreeVisitorVoid() {
                    override fun visitCallExpression(expression: KtCallExpression) {
                        super.visitCallExpression(expression)
                        val arguments = expression.valueArguments
                        if (arguments.size < 2) return
                        val callStartLine = file.text.substring(0, expression.textRange.startOffset).count { it == '\n' }
                        val callEndLine = file.text.substring(0, expression.textRange.endOffset).count { it == '\n' }
                        if (callStartLine == callEndLine) return
                        val lineByArgument = arguments.map { argument ->
                            file.text.substring(0, argument.textRange.startOffset).count { it == '\n' }
                        }
                        if (lineByArgument.first() == lineByArgument.last()) return
                        val isVararg = expression.calleeExpression?.text in varargFunctions
                        val hasUnnamed = arguments.any { argument ->
                            argument.getArgumentName() == null &&
                                !(isVararg && argument !is org.jetbrains.kotlin.psi.KtLambdaArgument)
                        }
                        val hasSameLine = lineByArgument.zipWithNext().any { (a, b) -> a == b }
                        if (hasUnnamed || hasSameLine) {
                            add(KotlinCallStyleViolation(lineByArgument.first() + 1, buildString {
                                if (hasUnnamed) append("all arguments must be named")
                                if (hasUnnamed && hasSameLine) append("; ")
                                if (hasSameLine) append("each argument must start on a new line")
                            }))
                        }
                    }
                })
            }
        } finally {
            Disposer.dispose(disposable)
        }
    }
}
