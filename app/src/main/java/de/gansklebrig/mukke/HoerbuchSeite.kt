package de.gansklebrig.mukke

import android.view.View

class HoerbuchSeite(a: MainActivity) : Seite(a) { override fun bauen(): View = a.senkrecht(kopfzeile(a, "Hörbücher", true)) }
