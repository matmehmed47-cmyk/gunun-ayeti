package net.gununayeti

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Kilit ekranına ne yazılacağı. Ayetler ve esma uygulamanın içindedir; ekranla kilit ekranı hep aynı ayeti gösterir. */
object Icerik {
    data class Gun(val meal: String, val ref: String, val esma: String)
    private class Liste(val bas: LocalDate, val ayet: JSONArray, val esma: JSONArray)
    @Volatile private var liste: Liste? = null

    private fun oku(c: Context, ad: String) = c.assets.open("www/$ad").bufferedReader().use { it.readText() }
    private fun yukle(c: Context): Liste = liste ?: Liste(LocalDate.parse(JSONObject(oku(c, "ayar.json")).getString("baslangic")),
        JSONArray(oku(c, "sirali.json")), JSONArray(oku(c, "esmalar.json"))).also { liste = it }

    fun bugun(c: Context, bugun: LocalDate = LocalDate.now(Vakit.TR)): Gun {
        val l = yukle(c)
        val g = maxOf(0L, ChronoUnit.DAYS.between(l.bas, bugun)).toInt()
        val a = l.ayet.getJSONObject(g % l.ayet.length()); val e = l.esma.getJSONArray(g % l.esma.length())
        return Gun(a.getString("meal"), "${a.getString("sure")} Suresi, ${a.getString("ref").substringAfter(':')}. ayet", "${e.getString(0)} · ${e.getString(1)}")
    }
}
