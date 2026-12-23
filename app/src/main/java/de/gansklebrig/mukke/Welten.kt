package de.gansklebrig.mukke

/**
 * Die Welten des Klangbilds als Schattierer (AGSL). Eingaben: R Größe, F Fahrt (wächst mit der Lautstärke), D Drehung
 * (wächst mit den Mitten), C Farbton (wandert langsam, schneller mit Höhen), B/M/H Bass/Mitten/Höhen, P Puls auf dem
 * Schlag, L Lautstärke, S das Spektrum in 16 Bändern. Farben warm, ohne Blau.
 */
object Welten {
    const val KOPF = """
uniform float2 R; uniform float F; uniform float D; uniform float C;
uniform float B; uniform float M; uniform float H; uniform float P; uniform float L;
uniform float S[16];
float h21(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float n2(float2 p) { float2 i = floor(p); float2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(h21(i), h21(i + float2(1.0, 0.0)), f.x), mix(h21(i + float2(0.0, 1.0)), h21(i + float2(1.0, 1.0)), f.x), f.y); }
float fbm(float2 p) { float a = 0.5; float s = 0.0; for (int i = 0; i < 4; i++) { s += a * n2(p); p = p * 2.03 + float2(17.1, 9.3); a *= 0.5; } return s; }
float sp(float x) { x = clamp(x, 0.0, 1.0) * 15.0; float v = 0.0; for (int i = 0; i < 16; i++) { v += S[i] * max(0.0, 1.0 - abs(x - float(i))); } return v; }
float gw(float t, float i) { float d = abs(t - i); return max(0.0, 1.0 - min(d, 5.0 - d)); }
float3 pal(float t) { t = fract(t) * 5.0;
  return float3(1.0, 0.82, 0.48) * gw(t, 0.0) + float3(1.0, 0.54, 0.24) * gw(t, 1.0) + float3(1.0, 0.30, 0.43) * gw(t, 2.0) + float3(0.85, 0.31, 0.84) * gw(t, 3.0) + float3(0.36, 0.90, 0.52) * gw(t, 4.0); }
half4 aus(float3 c, float2 xy) { float2 v = xy / R - 0.5; c *= 1.0 - dot(v, v) * 0.9; c = 1.0 - exp(-c * 1.7); return half4(half3(c), 1.0); }
"""

    private const val NEBEL = """
half4 main(float2 xy) {
  float2 uv = (xy - 0.5 * R) / R.y; uv *= 1.0 - B * 0.12;
  float c = cos(D * 0.15); float s = sin(D * 0.15); uv = float2(uv.x * c - uv.y * s, uv.x * s + uv.y * c);
  float2 q = float2(fbm(uv * 1.6 + float2(0.0, F * 0.22)), fbm(uv * 1.6 + float2(5.2, -F * 0.18)));
  float2 w = uv * 2.0 + q * (1.4 + B * 2.2);
  float2 r = float2(fbm(w + float2(1.7, 9.2) + F * 0.09), fbm(w + float2(8.3, 2.8) - F * 0.11));
  float f = fbm(uv * 2.2 + r * 2.0);
  float ring = sp(length(uv) * 1.3);
  float3 col = pal(C + f * 0.6 + length(q) * 0.3) * (f * f * 1.7 + 0.04) * (0.35 + L * 1.6);
  col += pal(C + 0.4 + r.y * 0.2) * pow(r.x, 3.0) * (0.3 + M * 2.2);
  col += pal(C + 0.2 + length(uv) * 0.4) * ring * ring * f * 0.9;
  col += float3(1.0, 0.93, 0.8) * pow(n2(uv * 38.0 + r * 5.0), 14.0) * H * 9.0;
  col *= 1.0 + P * 0.25;
  return aus(col, xy);
}
"""

    private const val TUNNEL = """
half4 main(float2 xy) {
  float2 uv = (xy - 0.5 * R) / R.y;
  uv += float2(sin(F * 0.13), cos(F * 0.11)) * 0.08;
  float a = atan(uv.y, uv.x); float rad = length(uv) * (1.0 - B * 0.14) + 0.0001;
  float z = 0.32 / rad + F * 1.3;
  float2 wand = float2(cos(a + D * 0.2) * 1.6, sin(a + D * 0.2) * 1.6);
  float w = fbm(wand + float2(0.0, z * 0.8));
  float w2 = fbm(wand * 2.0 - float2(z * 0.5, 3.0));
  float spek = sp(abs(a) / 3.14159);
  float rippe = 0.5 + 0.5 * sin(z * 5.0 + w * 3.0);
  float3 col = pal(C + z * 0.035 + w * 0.35) * (w * w * 1.3 + 0.05) * (0.3 + L * 1.3);
  col += pal(C + 0.25 + w2 * 0.3) * rippe * rippe * spek * 1.6;
  col += pal(C + 0.55) * pow(w2, 4.0) * H * 5.0 + pal(C + 0.4) * w * w2 * M * 0.8;
  col *= smoothstep(0.0, 0.5, rad);
  col += pal(C + 0.1) * (0.02 + B * 0.10 + P * 0.05) / (rad * rad * 9.0 + 0.12);
  return aus(col, xy);
}
"""

    private const val MANDALA = """
half4 main(float2 xy) {
  float2 uv = (xy - 0.5 * R) / R.y;
  float rad = length(uv) * (1.0 - B * 0.10); float a = atan(uv.y, uv.x) + D * 0.25;
  float seg = 3.14159 / 6.0; a = abs(mod(a, 2.0 * seg) - seg);
  float2 p = rad * float2(cos(a), sin(a));
  float verzug = fbm(p * 2.2 - float2(F * 0.10, 0.0));
  float f = fbm(p * 3.2 + float2(F * 0.22, 0.0) + verzug * (1.0 + B * 2.0));
  float g = fbm(p * 6.0 - float2(F * 0.3, D * 0.2) + f);
  float spek = sp(rad * 1.5);
  float linie = smoothstep(0.07 + spek * 0.10, 0.0, abs(f - 0.5));
  float kranz = smoothstep(0.035, 0.0, abs(fract(rad * 5.0 - F * 0.15) - 0.5) - 0.42) * spek;
  float3 col = pal(C + rad * 0.55 + f * 0.3) * linie * (0.25 + spek * 1.8 + L * 0.5);
  col += pal(C + 0.3 + g * 0.3) * f * f * (0.25 + M * 1.2);
  col += pal(C + 0.6 + rad * 0.3) * kranz * 1.2;
  col += float3(1.0, 0.93, 0.8) * pow(g, 6.0) * H * 4.0;
  col += pal(C) * (0.01 + P * 0.05 + B * 0.04) / (rad * rad * 14.0 + 0.1);
  return aus(col, xy);
}
"""

    private const val DUENEN = """
half4 main(float2 xy) {
  float2 u = xy / R; u.y = 1.0 - u.y; float seite = R.x / R.y;
  float3 col = mix(float3(0.012, 0.008, 0.012), pal(C + 0.15) * 0.22, pow(1.0 - u.y, 2.0));
  float licht = fbm(float2(u.x * 3.0 + D * 0.25, u.y * 1.6 - F * 0.05));
  col += pal(C + 0.5 + u.x * 0.25) * pow(licht, 3.0) * (0.15 + H * 3.0) * smoothstep(0.4, 0.95, u.y);
  col += float3(1.0, 0.95, 0.85) * pow(n2(u * float2(90.0 * seite, 90.0)), 22.0) * (0.5 + H * 3.0) * smoothstep(0.5, 0.9, u.y);
  float2 so = (u - float2(0.5, 0.56)) * float2(seite, 1.0); float d = length(so);
  col += pal(C) * (0.010 + B * 0.020 + P * 0.008) / (d * d + 0.012);
  col = mix(col, pal(C + 0.05) * 1.2, smoothstep(0.105 + B * 0.02, 0.095 + B * 0.02, d));
  float spek = sp(abs(u.x - 0.5) * 2.0);
  for (int i = 0; i < 6; i++) {
    float fi = float(i); float nah = fi / 5.0;
    float x = u.x * (1.3 + fi * 0.5) + F * (0.03 + fi * 0.05) + fi * 7.3;
    float kamm = 0.50 - nah * 0.44 + (fbm(float2(x, fi * 3.1)) - 0.5) * 0.26 + spek * 0.13 * (1.0 - nah * 0.7);
    float maske = smoothstep(kamm + 0.004, kamm, u.y);
    float3 berg = pal(C + 0.12 * fi + 0.2) * (0.03 + 0.07 * nah) * (0.6 + L);
    berg += pal(C + 0.12 * fi) * exp(-max(0.0, kamm - u.y) * (40.0 - nah * 20.0)) * (0.20 + M * 0.9 + spek * 0.5);
    col = mix(col, berg, maske);
  }
  return aus(col, xy);
}
"""

    private const val POLARLICHT = """
half4 main(float2 xy) {
  float2 u = xy / R; u.y = 1.0 - u.y; float seite = R.x / R.y;
  float3 col = float3(0.012, 0.008, 0.014) + pal(C + 0.3) * 0.03 * (1.0 - u.y);
  col += float3(1.0, 0.95, 0.85) * pow(n2(u * float2(80.0 * seite, 80.0) + 3.0), 24.0) * (0.6 + H * 2.0);
  for (int i = 0; i < 5; i++) {
    float fi = float(i);
    float x = u.x * (1.1 + fi * 0.35) + fi * 3.7;
    float wog = fbm(float2(x * 1.4 + D * 0.3 + fi, F * 0.12 + fi * 2.0));
    float fuss = 0.16 + fi * 0.09 + (wog - 0.5) * 0.34;
    float kraft = sp(fract(u.x * 0.55 + fi * 0.19 + wog * 0.25));
    float kopf = fuss + 0.14 + kraft * 0.55 + B * 0.06;
    float vorhang = smoothstep(fuss - 0.015, fuss + 0.02, u.y) * smoothstep(kopf, fuss, u.y);
    float strahl = 0.55 + 0.45 * n2(float2(x * 26.0 + wog * 9.0, F * 0.3));
    col += pal(C + fi * 0.13 + u.y * 0.35) * vorhang * strahl * (0.16 + kraft * 1.5 + L * 0.3);
    col += pal(C + fi * 0.13) * exp(-abs(u.y - fuss) * 70.0) * (0.10 + M * 0.8);
  }
  float see = smoothstep(0.10, 0.0, u.y);
  col = mix(col, col * 0.4 + pal(C + 0.2) * 0.05 * (1.0 + P), see);
  return aus(col, xy);
}
"""
    val ALLE = listOf(NEBEL, TUNNEL, MANDALA, DUENEN, POLARLICHT)
}
