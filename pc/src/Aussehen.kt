package de.gansklebrig.mukke.pc

import java.awt.*
import java.util.concurrent.TimeUnit
import javax.swing.*

/** Ein Farbschema; nirgends Blau. [gold] ist der Akzent, [hell] die Überschriften. */
class Schema(val name: String, val titel: String, private val d: IntArray, private val h: IntArray) { fun farben(licht: Boolean) = if (licht) h else d }
//                                       Grund     Fläche    Fläche2   Linie     Drüber    Akzent    Überschr. Text      Matt
private fun hell(akzent: Int, kopf: Int) = intArrayOf(0xF8F5EE, 0xEFEADF, 0xE4DDCD, 0xD3CAB6, 0xE9E3D6, akzent, kopf, 0x211C12, 0x665D4B)
val SCHEMATA = listOf(
    Schema("gold", "Schwarz-Gold", intArrayOf(0x0B0A08, 0x15120D, 0x1F1A12, 0x2C2519, 0x231D13, 0xC9A961, 0xE9D7A5, 0xEDE6D6, 0x9C927E), hell(0x856417, 0x4A3910)),
    Schema("glut", "Glut", intArrayOf(0x0E0A08, 0x1A120D, 0x251911, 0x382518, 0x2A1C12, 0xE07F3F, 0xF6C79B, 0xF1E6DC, 0xA8937F), hell(0xA84A12, 0x5E2A0A)),
    Schema("moos", "Moos", intArrayOf(0x090C08, 0x11160F, 0x1A2116, 0x28331F, 0x1D2618, 0x94B66F, 0xD5E5BE, 0xE7ECDF, 0x929C86), hell(0x4C6B28, 0x2C3F17)),
    Schema("wein", "Wein", intArrayOf(0x0E080A, 0x1A1013, 0x25171B, 0x382329, 0x2A1A1F, 0xD5788A, 0xF3C6CF, 0xF0E4E6, 0xA58F94), hell(0x9A3148, 0x5B1B2A)),
    Schema("graphit", "Graphit", intArrayOf(0x0C0C0C, 0x151515, 0x1F1F1E, 0x2E2D2B, 0x232322, 0xDAD4C8, 0xF2EEE6, 0xE9E7E2, 0x9A9892), hell(0x4A4740, 0x2A2824)))

/** Die gültigen Farben. Immer beim Zeichnen lesen, nie merken: Sie wechseln mit dem Schema. */
object C { var GRUND = Color.BLACK; private set; var FLAECHE = Color.BLACK; private set; var FLAECHE2 = Color.BLACK; private set; var LINIE = Color.BLACK; private set; var DRUEBER = Color.BLACK; private set; var GOLD = Color.WHITE; private set; var HELL = Color.WHITE; private set; var TEXT = Color.WHITE; private set; var MATT = Color.WHITE; private set; val WARN get() = if (licht) Color(0xA83E12) else Color(0xE0834F)
    var licht = false; private set
    fun setzen() { licht = when (Einst.text("modus", "dunkel")) { "hell" -> true; "windows" -> windowsHell(); else -> false }; val f = (SCHEMATA.firstOrNull { it.name == Einst.text("schema", "gold") } ?: SCHEMATA[0]).farben(licht).map { Color(it) }; GRUND = f[0]; FLAECHE = f[1]; FLAECHE2 = f[2]; LINIE = f[3]; DRUEBER = f[4]; GOLD = f[5]; HELL = f[6]; TEXT = f[7]; MATT = f[8]
        for (k in listOf("MenuItem", "Menu")) { UIManager.put("$k.selectionBackground", FLAECHE2); UIManager.put("$k.selectionForeground", GOLD) }; UIManager.put("ToolTip.background", FLAECHE2); UIManager.put("ToolTip.foreground", TEXT); UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINIE), BorderFactory.createEmptyBorder(5, 8, 5, 8))); UIManager.put("ToolTip.font", Schrift.n(12)) }
    fun durch(c: Color, a: Int) = Color(c.red, c.green, c.blue, a)
    private fun windowsHell() = Ort.windows && try { Werkzeug.lauf("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme", sek = 3)?.toString(Charsets.ISO_8859_1)?.contains("0x1") == true } catch (_: Exception) { false }
}

/** Färbt die Titelleiste von Windows passend ein (ab Windows 10 dunkel, ab Windows 11 genau in der Fensterfarbe). Java kann das nicht selbst, darum einmal kurz über PowerShell. */
object Titelleiste {
    /** Wie viele Fenster zuletzt gefärbt wurden; -1 = noch nie gelaufen. */
    @Volatile var gefaerbt = -1; private set
    fun faerben() { if (!Ort.windows) return; val dunkel = if (C.licht) 0 else 1; val bgr = { c: Color -> (c.blue shl 16) or (c.green shl 8) or c.red }; val grund = bgr(C.GRUND); val schrift = bgr(C.TEXT); val rand = bgr(C.LINIE); val ich = ProcessHandle.current().pid()
        val s = """
${'$'}q = @'
using System; using System.Runtime.InteropServices;
public static class Leiste {
  delegate bool F(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(F f, IntPtr l);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint p);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int a, ref int v, int n);
  public static int Los(uint pid, int dunkel, int grund, int schrift, int rand) { int z = 0;
    EnumWindows((h, l) => { uint p; GetWindowThreadProcessId(h, out p); if (p == pid && IsWindowVisible(h)) { if (DwmSetWindowAttribute(h, 20, ref dunkel, 4) == 0) z++; DwmSetWindowAttribute(h, 35, ref grund, 4); DwmSetWindowAttribute(h, 36, ref schrift, 4); DwmSetWindowAttribute(h, 34, ref rand, 4); } return true; }, IntPtr.Zero); return z; }
}
'@
Add-Type -TypeDefinition ${'$'}q
[Leiste]::Los($ich, $dunkel, $grund, $schrift, $rand)
"""
        Ort.im { try { val p = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", "-").redirectErrorStream(true).start(); p.outputStream.use { it.write((s + "\n").toByteArray()) }; val t = p.inputStream.readBytes().toString(Charsets.UTF_8).trim(); if (!p.waitFor(20, TimeUnit.SECONDS)) p.destroyForcibly(); gefaerbt = t.lines().last().trim().toIntOrNull() ?: 0; Ort.echo("Titelleiste: ${t.takeLast(300)}") } catch (e: Exception) { Ort.echo("Titelleiste: $e") } } }
}

/** Dateien und Ordner wählen im Aussehen von Windows statt im alten Java-Kleid. */
/** Ohne die Symbolleiste von Windows: Die holte ihre Bilder auf dem Oberflächen-Faden und hielt das Fenster sekundenlang an. Dafür stehen die Laufwerke als Knöpfe daneben. */
private class Waehler : JFileChooser() {
    init { val l: List<java.io.File> = java.io.File.listRoots()?.toList() ?: listOf(); if (Ort.windows && l.isNotEmpty()) accessory = JPanel().apply { layout = BoxLayout(this, BoxLayout.Y_AXIS); border = BorderFactory.createEmptyBorder(0, 10, 0, 0); add(JLabel("Laufwerke")); add(javax.swing.Box.createVerticalStrut(6)); for (w in l) { add(JButton(w.path).apply { maximumSize = Dimension(150, 32); addActionListener { currentDirectory = w } }); add(javax.swing.Box.createVerticalStrut(4)) } } }
    override fun updateUI() { putClientProperty("FileChooser.useShellFolder", false); super.updateUI() } }
fun waehler(): JFileChooser { val alt = UIManager.getLookAndFeel(); return try { if (Ort.windows) UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); Waehler() } finally { UIManager.setLookAndFeel(alt); C.setzen() } }
