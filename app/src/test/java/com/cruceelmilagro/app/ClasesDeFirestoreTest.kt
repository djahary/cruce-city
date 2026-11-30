package com.cruceelmilagro.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Vigila el fallo que cerró el chat en la 1.0 y la 1.0.1 (decisión 0033): R8 quitó el constructor sin argumentos de `MessageModel` (estaba en `ui.chat`,
 * y `proguard-rules.pro` solo conserva `data.model.**`) y `toObject` falló con «does not define a no-argument constructor», solo en la release.
 *
 * Regla: **toda clase que se pase a `toObject`/`toObjects` o se escriba con `set(objeto)`/`add(objeto)` debe estar en `data.model` o llevar `@Keep`**.
 * Recorre el código fuente (`app/src/main/java`), así que no necesita Android.
 */
class ClasesDeFirestoreTest {

    private val raiz = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private val fuentes: List<Pair<File, String>> = raiz.walkTopDown().filter { it.isFile && it.extension == "kt" }
        .map { it to it.readText() }.toList()

    private fun nombreSimple(c: String) = c.substringAfterLast('.')

    /** Clases que Firestore lee: `toObject(X::class.java)` y `toObjects(X::class.java)`. */
    private fun clasesLeidas(): Set<String> {
        val re = Regex("""toObjects?\(\s*([\w.]+)::class\.java""")
        return fuentes.flatMap { (_, t) -> re.findAll(t).map { nombreSimple(it.groupValues[1]) }.toList() }.toSet()
    }

    /** Clases que la app escribe como objeto: `.set(x)` / `.add(x)` con `val x = Clase(...)` en el mismo archivo. */
    private fun clasesEscritas(): Set<String> {
        val uso = Regex("""\.(?:set|add)\(\s*(\w+)\s*[,)]""")
        val out = mutableSetOf<String>()
        for ((_, t) in fuentes) {
            for (m in uso.findAll(t)) {
                val v = m.groupValues[1]
                Regex("""(?:val|var)\s+$v\s*=\s*([A-Z]\w+)\(""").find(t)?.let { out += it.groupValues[1] }
            }
        }
        return out   // las clases sin declaración en el código (Timestamp, HashMap…) se ignoran en `declaraciones`
    }

    /** Las declaraciones `class Nombre` de todo el código, con su ruta y si están protegidas. */
    private fun declaraciones(nombre: String): List<Pair<String, Boolean>> {
        val re = Regex("""(^|\n)([^\n]*)\bclass\s+$nombre\b""")
        val res = mutableListOf<Pair<String, Boolean>>()
        for ((f, t) in fuentes) {
            val lineas = t.lines()
            lineas.forEachIndexed { i, l ->
                if (Regex("""\bclass\s+$nombre\b""").containsMatchIn(l) && !l.trimStart().startsWith("//") && !l.trimStart().startsWith("*")) {
                    val ruta = f.path.replace('\\', '/')
                    val enModelo = "/data/model/" in ruta
                    val conKeep = (maxOf(0, i - 3)..i).any { "@androidx.annotation.Keep" in lineas[it] || "@Keep" in lineas[it] }
                    res += ruta to (enModelo || conKeep)
                }
            }
        }
        return res
    }

    @Test fun elDetectorEncuentraLasClasesQueSeLeen() {
        // si el patrón dejara de funcionar, la prueba de abajo pasaría en falso
        val leidas = clasesLeidas()
        assertTrue("MessageModel debe aparecer entre las leídas: $leidas", "MessageModel" in leidas)
        assertTrue("ChatModel debe aparecer: $leidas", "ChatModel" in leidas)
        assertTrue("Producto debe aparecer: $leidas", "Producto" in leidas)
        assertTrue("las escritas deben incluir MessageModel y Resena: ${clasesEscritas()}", clasesEscritas().containsAll(setOf("MessageModel", "Resena")))
    }

    @Test fun todaClaseDeFirestoreEstaEnDataModelOLlevaKeep() {
        val faltan = mutableListOf<String>()
        for (nombre in (clasesLeidas() + clasesEscritas()).sorted()) {
            val decl = declaraciones(nombre)
            if (decl.isEmpty()) continue            // clase de una librería (p. ej. `Timestamp`)
            decl.filter { !it.second }.forEach { faltan += "$nombre → ${it.first.substringAfter("src/main/java/")}" }
        }
        assertTrue(
            "Estas clases las lee o escribe Firestore y R8 puede quitarles el constructor o los miembros (cierra la app en la release). " +
                "Muévelas a data.model o ponles @androidx.annotation.Keep:\n" + faltan.joinToString("\n"),
            faltan.isEmpty()
        )
    }
}
