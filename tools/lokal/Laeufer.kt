// Führt alle @Test-Methoden der übergebenen Klassen aus (lokaler Ersatz für Gradle).
import java.lang.reflect.InvocationTargetException

fun main(args: Array<String>) {
    var ok = 0; var fehler = 0
    for (name in args) {
        val k = Class.forName(name)
        for (m in k.declaredMethods.filter { it.isAnnotationPresent(org.junit.Test::class.java) }.sortedBy { it.name }) {
            val o = k.getDeclaredConstructor().newInstance()
            try { m.invoke(o); ok++ }
            catch (e: InvocationTargetException) { fehler++; println("FEHLER ${k.simpleName}.${m.name}: ${e.targetException}") }
            finally { k.declaredMethods.filter { it.isAnnotationPresent(org.junit.After::class.java) }.forEach { it.invoke(o) } }
        }
    }
    println("$ok bestanden, $fehler Fehler")
    if (fehler > 0) kotlin.system.exitProcess(1)
}
