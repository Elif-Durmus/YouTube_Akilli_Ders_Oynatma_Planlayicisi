package com.example.myapplication

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SistemAnalizi {

    private const val PREF_NAME = "SistemAnalizKayitlari_v1_1"

    fun algoritmaSuresiKaydet(algoritma: String, sureMs: Double, yerlesenVideo: Int, toplamVideo: Int) {
        val sp = UygulamaBaglami.context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) ?: return
        val mevcutSayac = sp.getInt("${algoritma}_sayac", 0) + 1
        val toplamSure = sp.getFloat("${algoritma}_toplam_ms", 0f) + sureMs.toFloat()

        sp.edit()
            .putInt("${algoritma}_sayac", mevcutSayac)
            .putFloat("${algoritma}_toplam_ms", toplamSure)
            .putString(
                "son_plan_ozeti",
                "$algoritma ($yerlesenVideo/$toplamVideo video, ${String.format(Locale.US, "%.2f", sureMs)} ms)"
            )
            .apply()
    }

    fun hataKaydiEkle(kaynak: String, mesaj: String) {
        val sp = UygulamaBaglami.context?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) ?: return
        val saat = SimpleDateFormat("HH:mm:ss", Locale("tr")).format(Date())
        val yeniSatir = "[$saat] $kaynak: $mesaj"
        val eskiler = sp.getString("hata_loglari", "") ?: ""
        val guncelListe = (listOf(yeniSatir) + eskiler.split("\n").filter { it.isNotEmpty() }).take(5)
        val toplamHata = sp.getInt("toplam_hata_sayisi", 0) + 1

        sp.edit()
            .putString("hata_loglari", guncelListe.joinToString("\n"))
            .putInt("toplam_hata_sayisi", toplamHata)
            .apply()
    }

    fun surum11AnalizRaporuOlustur(context: Context): String {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

        val sptSayac = sp.getInt("SPT_sayac", 0)
        val sptOrt = if (sptSayac > 0) sp.getFloat("SPT_toplam_ms", 0f) / sptSayac else 0f

        val greedySayac = sp.getInt("LOAD_BALANCE_sayac", 0)
        val greedyOrt = if (greedySayac > 0) sp.getFloat("LOAD_BALANCE_toplam_ms", 0f) / greedySayac else 0f

        val toplamHata = sp.getInt("toplam_hata_sayisi", 0)
        val hataLoglari = sp.getString("hata_loglari", "") ?: ""
        val sonPlan = sp.getString("son_plan_ozeti", "Henüz hesaplama yapılmadı")

        return """
            Algoritma Çalışma Süreleri:
            • SPT Ortalaması: ${String.format(Locale.US, "%.2f", sptOrt)} ms ($sptSayac kez)
            • Yük Denge Ortalaması: ${String.format(Locale.US, "%.2f", greedyOrt)} ms ($greedySayac kez)
            • Son İşlem: $sonPlan

            Bağlantı ve API Hataları ($toplamHata):
            ${if (hataLoglari.isEmpty()) "• Kayıtlı hata yok." else hataLoglari}
        """.trimIndent()
    }
}

object UygulamaBaglami {
    var context: Context? = null
}