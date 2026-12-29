package de.gansklebrig.mukke.pc

import java.util.concurrent.TimeUnit

/**
 * Anlagen holen sich den Ton selbst bei Mukke ab; das muss die Windows-Firewall zulassen. Freigegeben wird nur dieses Programm und nur fürs eigene Netz,
 * und nur, wenn der Nutzer es anstößt: Windows fragt dann noch einmal selbst nach. Wer beim ersten Mal „Abbrechen“ gewählt hat, hat eine Sperr-Regel, die hier mit verschwindet.
 */
object Firewall { const val REGEL = "Mukke (WLAN-Anlagen)"
    private fun b64(s: String) = java.util.Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_16LE))
    fun skript(exe: String) = "\$ErrorActionPreference='Stop'; \$p='${exe.replace("'", "''")}'; Get-NetFirewallApplicationFilter -Program \$p -ErrorAction SilentlyContinue | Get-NetFirewallRule | Where-Object { \$_.Direction -eq 'Inbound' } | Remove-NetFirewallRule; New-NetFirewallRule -DisplayName '$REGEL' -Direction Inbound -Action Allow -Program \$p -RemoteAddress LocalSubnet -Profile Any | Out-Null"
    /** Hintergrund. true = freigegeben. */
    fun freigeben(): Boolean { if (!Ort.windows) return false; val exe = ProcessHandle.current().info().command().orElse(null) ?: return false
        val aussen = "try { \$x = Start-Process powershell -Verb RunAs -WindowStyle Hidden -Wait -PassThru -ArgumentList '-NoProfile','-NonInteractive','-EncodedCommand','${b64(skript(exe))}'; exit \$x.ExitCode } catch { exit 9 }"
        return try { val p = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", b64(aussen)).redirectErrorStream(true).start(); p.inputStream.readBytes(); p.waitFor(3, TimeUnit.MINUTES) && p.exitValue() == 0 } catch (_: Exception) { false }.also { Ort.echo("Firewall freigegeben: $it") } } }
