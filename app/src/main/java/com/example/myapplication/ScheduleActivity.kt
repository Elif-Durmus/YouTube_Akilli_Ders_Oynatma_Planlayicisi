package com.example.myapplication

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import com.google.android.material.button.MaterialButton
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

class ScheduleActivity : AppCompatActivity() {

    private lateinit var tvPlanOzeti: TextView
    private lateinit var recyclerViewTakvim: RecyclerView
    private lateinit var btnYeniPlanYap: Button
    private lateinit var btnAlgoritmaSpt: MaterialButton
    private lateinit var btnAlgoritmaLoadBalance: MaterialButton
    private lateinit var btnAlgoritmaKarsilastir: MaterialButton

    // 9. Hafta Taşan İçerikler Paneli
    private lateinit var cardTasanIcerikler: CardView
    private lateinit var tvSptTasanlar: TextView
    private lateinit var tvGreedyTasanlar: TextView

    // 10. Hafta İlerleme Grafiği ve SQLite Veritabanı
    private lateinit var tvIlerlemeBaslik: TextView
    private lateinit var tvIlerlemeDetay: TextView
    private lateinit var progressBarIlerleme: ProgressBar
    private lateinit var dbHelper: ProgressDbHelper

    private var gelenDersler = ArrayList<Lecture>()
    private var seciliAlgoritma = "SPT"
    private var backendUrl = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_schedule)

        dbHelper = ProgressDbHelper(this)
        UygulamaBaglami.context = applicationContext

        val btnTakvimGeri = findViewById<ImageButton>(R.id.btnTakvimGeri)
        btnTakvimGeri.setOnClickListener {
            finish()
        }

        tvPlanOzeti = findViewById(R.id.tvPlanOzeti)
        recyclerViewTakvim = findViewById(R.id.recyclerViewTakvim)
        btnYeniPlanYap = findViewById(R.id.btnYeniPlanYap)
        btnAlgoritmaSpt = findViewById(R.id.btnAlgoritmaSpt)
        btnAlgoritmaLoadBalance = findViewById(R.id.btnAlgoritmaLoadBalance)
        btnAlgoritmaKarsilastir = findViewById(R.id.btnAlgoritmaKarsilastir)

        cardTasanIcerikler = findViewById(R.id.cardTasanIcerikler)
        tvSptTasanlar = findViewById(R.id.tvSptTasanlar)
        tvGreedyTasanlar = findViewById(R.id.tvGreedyTasanlar)

        tvIlerlemeBaslik = findViewById(R.id.tvIlerlemeBaslik)
        tvIlerlemeDetay = findViewById(R.id.tvIlerlemeDetay)
        progressBarIlerleme = findViewById(R.id.progressBarIlerleme)

        recyclerViewTakvim.layoutManager = LinearLayoutManager(this)

        val sp = getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE)
        val kayitliAlgoritma = sp.getString("aktifAlgoritma", "SPT") ?: "SPT"
        seciliAlgoritma = if (kayitliAlgoritma == "LOAD_BALANCE") "LOAD_BALANCE" else "SPT"

        backendUrl = (intent.getStringExtra("backendUrl") ?: "").trimEnd('/')
        val aktarilanListe = intent.getSerializableExtra("mevcutDersler") as? ArrayList<Lecture>
        if (aktarilanListe != null && aktarilanListe.isNotEmpty()) {
            gelenDersler = aktarilanListe
        }

        btnAlgoritmaSpt.setOnClickListener {
            seciliAlgoritma = "SPT"
            getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE).edit()
                .putString("aktifAlgoritma", "SPT")
                .apply()
            butonGorunumunuGuncelle()
            kayitliPlaniYukle()
            Toast.makeText(this, "Yöntem değiştirildi: SPT (Kısa Önce)", Toast.LENGTH_SHORT).show()
        }

        btnAlgoritmaLoadBalance.setOnClickListener {
            seciliAlgoritma = "LOAD_BALANCE"
            getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE).edit()
                .putString("aktifAlgoritma", "LOAD_BALANCE")
                .apply()
            butonGorunumunuGuncelle()
            kayitliPlaniYukle()
            Toast.makeText(this, "Yöntem değiştirildi: Yük Dengeleme", Toast.LENGTH_SHORT).show()
        }

        btnAlgoritmaKarsilastir.setOnClickListener {
            seciliAlgoritma = "KARSILASTIR"
            butonGorunumunuGuncelle()
            kayitliPlaniYukle()
        }

        butonGorunumunuGuncelle()
        ilerlemeGrafiginiGuncelle()
        kayitliPlaniYukle()
        flaskVeritabanindanIlerlemeyiCek()

        btnYeniPlanYap.setOnClickListener {
            planSihirbaziniAc()
        }

        tvPlanOzeti.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Sistem Performans ve Hata Özeti")
                .setMessage(SistemAnalizi.surum11AnalizRaporuOlustur(this))
                .setPositiveButton("Kapat", null)
                .show()
        }
    }

    private fun dersAnahtari(ders: Lecture): String {
        return ders.youtubeVideoId.ifEmpty { ders.id }
    }

    private fun flaskVeritabanindanIlerlemeyiCek() {
        if (backendUrl.isEmpty()) return

        val url = "$backendUrl/api/ilerleme"
        val istek = object : JsonObjectRequest(
            Request.Method.GET, url, null,
            { response ->
                val keys = response.keys()
                while (keys.hasNext()) {
                    val videoId = keys.next()
                    val durum = response.optString(videoId, ProgressDbHelper.DURUM_BEKLIYOR)
                    dbHelper.durumKaydet(videoId, durum)
                }
                ilerlemeGrafiginiGuncelle()
                kayitliPlaniYukle()
            },
            { }
        ) {
            override fun getHeaders(): MutableMap<String, String> =
                hashMapOf("ngrok-skip-browser-warning" to "true")
        }
        Volley.newRequestQueue(this).add(istek)
    }

    private fun durumVeritabaninaKaydet(videoKey: String, yeniDurum: String) {
        dbHelper.durumKaydet(videoKey, yeniDurum)
        ilerlemeGrafiginiGuncelle()

        if (backendUrl.isEmpty()) return

        val url = "$backendUrl/api/ilerleme"
        val body = JSONObject().apply {
            put("video_id", videoKey)
            put("durum", yeniDurum)
        }

        val istek = object : JsonObjectRequest(
            Request.Method.POST, url, body,
            { },
            { }
        ) {
            override fun getHeaders(): MutableMap<String, String> =
                hashMapOf("ngrok-skip-browser-warning" to "true")
        }
        Volley.newRequestQueue(this).add(istek)
    }

    private fun ilerlemeGrafiginiGuncelle() {
        if (gelenDersler.isEmpty()) return

        val durumMap = dbHelper.tumDurumlariGetir()
        var tamamlananSayisi = 0
        var ertelenenSayisi = 0
        var tamamlananSaniye = 0L
        val toplamSaniye = gelenDersler.sumOf { it.durationSeconds.toLong() }

        for (ders in gelenDersler) {
            when (durumMap[dersAnahtari(ders)]) {
                ProgressDbHelper.DURUM_TAMAMLANDI -> {
                    tamamlananSayisi++
                    tamamlananSaniye += ders.durationSeconds.toLong()
                }
                ProgressDbHelper.DURUM_ERTELENDI -> {
                    ertelenenSayisi++
                }
            }
        }

        val yuzde = if (toplamSaniye > 0) {
            ((tamamlananSaniye * 100) / toplamSaniye).toInt()
        } else 0

        progressBarIlerleme.progress = yuzde
        tvIlerlemeBaslik.text = "İzleme İlerlemesi: %$yuzde ($tamamlananSayisi/${gelenDersler.size} video)"
        tvIlerlemeDetay.text = "$tamamlananSayisi Tamamlandı • $ertelenenSayisi Ertelendi"
    }

    private fun butonGorunumunuGuncelle() {
        val aktifArkaPlan = ContextCompat.getColor(this, R.color.slate_primary)
        val pasifArkaPlan = ContextCompat.getColor(this, R.color.ice_surface)
        val pasifYazi = ContextCompat.getColor(this, R.color.slate_dark)

        btnAlgoritmaSpt.setBackgroundColor(if (seciliAlgoritma == "SPT") aktifArkaPlan else pasifArkaPlan)
        btnAlgoritmaSpt.setTextColor(if (seciliAlgoritma == "SPT") Color.WHITE else pasifYazi)

        btnAlgoritmaLoadBalance.setBackgroundColor(if (seciliAlgoritma == "LOAD_BALANCE") aktifArkaPlan else pasifArkaPlan)
        btnAlgoritmaLoadBalance.setTextColor(if (seciliAlgoritma == "LOAD_BALANCE") Color.WHITE else pasifYazi)

        btnAlgoritmaKarsilastir.setBackgroundColor(if (seciliAlgoritma == "KARSILASTIR") aktifArkaPlan else pasifArkaPlan)
        btnAlgoritmaKarsilastir.setTextColor(if (seciliAlgoritma == "KARSILASTIR") Color.WHITE else pasifYazi)
    }

    private fun dakikayiFormatla(dakika: Long): String {
        val sa = dakika / 60
        val dk = dakika % 60
        return when {
            sa > 0 && dk > 0L -> "$sa sa $dk dk"
            sa > 0 && dk == 0L -> "$sa sa"
            else -> "$dk dk"
        }
    }

    private fun planSihirbaziniAc() {
        if (gelenDersler.isEmpty()) {
            Toast.makeText(this, "Önce ana ekrandan bir oynatma listesi seçmelisiniz.", Toast.LENGTH_LONG).show()
            return
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_plan_olustur, null)
        val tvVideoBilgi = dialogView.findViewById<TextView>(R.id.tvDialogVideoBilgi)
        val btnTarihSec = dialogView.findViewById<MaterialButton>(R.id.btnTarihSec)
        val etSaat = dialogView.findViewById<EditText>(R.id.etDialogSaat)
        val etDakika = dialogView.findViewById<EditText>(R.id.etDialogDakika)
        val tvHata = dialogView.findViewById<TextView>(R.id.tvDialogHata)

        val btnDialogSpt = dialogView.findViewById<MaterialButton>(R.id.btnDialogYontemSpt)
        val btnDialogGreedy = dialogView.findViewById<MaterialButton>(R.id.btnDialogYontemGreedy)
        var dialogSeciliYontem = if (seciliAlgoritma == "LOAD_BALANCE") "LOAD_BALANCE" else "SPT"

        fun dialogYontemStiliniGuncelle() {
            val aktif = ContextCompat.getColor(this, R.color.slate_primary)
            val pasif = ContextCompat.getColor(this, R.color.ice_card_tint)
            val koyu = ContextCompat.getColor(this, R.color.slate_dark)

            if (dialogSeciliYontem == "SPT") {
                btnDialogSpt.setBackgroundColor(aktif)
                btnDialogSpt.setTextColor(Color.WHITE)
                btnDialogGreedy.setBackgroundColor(pasif)
                btnDialogGreedy.setTextColor(koyu)
            } else {
                btnDialogGreedy.setBackgroundColor(aktif)
                btnDialogGreedy.setTextColor(Color.WHITE)
                btnDialogSpt.setBackgroundColor(pasif)
                btnDialogSpt.setTextColor(koyu)
            }
        }
        dialogYontemStiliniGuncelle()

        btnDialogSpt.setOnClickListener {
            dialogSeciliYontem = "SPT"
            dialogYontemStiliniGuncelle()
        }

        btnDialogGreedy.setOnClickListener {
            dialogSeciliYontem = "LOAD_BALANCE"
            dialogYontemStiliniGuncelle()
        }

        tvVideoBilgi.text = "Seçili listede ${gelenDersler.size} ders videosu bulunuyor"

        val seciliTakvim = Calendar.getInstance()
        val tarihFormati = SimpleDateFormat("dd MMMM yyyy, EEEE", Locale("tr"))
        btnTarihSec.text = "📅 ${tarihFormati.format(seciliTakvim.time)}"

        btnTarihSec.setOnClickListener {
            DatePickerDialog(
                this,
                { _, yil, ay, gun ->
                    seciliTakvim.set(yil, ay, gun)
                    btnTarihSec.text = "📅 ${tarihFormati.format(seciliTakvim.time)}"
                },
                seciliTakvim.get(Calendar.YEAR),
                seciliTakvim.get(Calendar.MONTH),
                seciliTakvim.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        val gunButonMap = listOf(
            Calendar.MONDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunPzt),
            Calendar.TUESDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunSal),
            Calendar.WEDNESDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunCar),
            Calendar.THURSDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunPer),
            Calendar.FRIDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunCum),
            Calendar.SATURDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunCmt),
            Calendar.SUNDAY to dialogView.findViewById<MaterialButton>(R.id.btnGunPaz)
        )

        val seciliGunler = mutableSetOf(
            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY
        )

        fun gunButonStiliniGuncelle(btn: MaterialButton, seciliMi: Boolean) {
            if (seciliMi) {
                btn.setBackgroundColor(ContextCompat.getColor(this, R.color.slate_primary))
                btn.setTextColor(Color.WHITE)
            } else {
                btn.setBackgroundColor(ContextCompat.getColor(this, R.color.ice_surface))
                btn.setTextColor(ContextCompat.getColor(this, R.color.slate_dark))
            }
        }

        for ((gunKodu, buton) in gunButonMap) {
            gunButonStiliniGuncelle(buton, seciliGunler.contains(gunKodu))
            buton.setOnClickListener {
                if (seciliGunler.contains(gunKodu)) {
                    seciliGunler.remove(gunKodu)
                    gunButonStiliniGuncelle(buton, false)
                } else {
                    seciliGunler.add(gunKodu)
                    gunButonStiliniGuncelle(buton, true)
                }
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Çalışma Planı Parametreleri")
            .setView(dialogView)
            .setPositiveButton("Takvimi Oluştur", null)
            .setNegativeButton("İptal", null)
            .create()

        dialog.setOnShowListener {
            val btnOlustur = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            btnOlustur.setOnClickListener {
                val girilenSaat = etSaat.text.toString().toLongOrNull() ?: 0L
                val girilenDk = etDakika.text.toString().toLongOrNull() ?: 0L
                val toplamGunlukDakika = (girilenSaat * 60) + girilenDk

                when {
                    seciliGunler.isEmpty() -> {
                        tvHata.text = "⚠️ Lütfen haftada en az 1 çalışma günü seçin."
                        tvHata.visibility = View.VISIBLE
                    }
                    toplamGunlukDakika !in 30..120 -> {
                        tvHata.text = "⚠️ Günlük süre bütçesi 30 ile 120 dakika arasında olmalıdır (Girilen: $toplamGunlukDakika dk)."
                        tvHata.visibility = View.VISIBLE
                    }
                    else -> {
                        tvHata.visibility = View.GONE
                        val siraliSeciliGunler = listOf(
                            Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                            Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
                        ).filter { seciliGunler.contains(it) }

                        seciliAlgoritma = dialogSeciliYontem
                        butonGorunumunuGuncelle()

                        val gunlerString = siraliSeciliGunler.joinToString(",")
                        planiKaydet(siraliSeciliGunler.size, toplamGunlukDakika, seciliTakvim.timeInMillis, gunlerString)
                        planiHesaplaVeGoster(siraliSeciliGunler, toplamGunlukDakika, seciliTakvim.timeInMillis)
                        dialog.dismiss()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun gercekTarihEtiketleriniUret(baslangicMillis: Long, seciliGunKodlari: List<Int>): List<String> {
        val etiketler = ArrayList<String>()
        val takvim = Calendar.getInstance().apply { timeInMillis = baslangicMillis }
        val kisaFormat = SimpleDateFormat("dd MMM EEEE", Locale("tr"))

        var bakilanGunSayisi = 0
        while (etiketler.size < seciliGunKodlari.size && bakilanGunSayisi < 14) {
            val haftaninGunu = takvim.get(Calendar.DAY_OF_WEEK)
            if (seciliGunKodlari.contains(haftaninGunu)) {
                etiketler.add(kisaFormat.format(takvim.time))
            }
            takvim.add(Calendar.DAY_OF_YEAR, 1)
            bakilanGunSayisi++
        }
        return etiketler
    }

    private fun planiHesaplaVeGoster(
        seciliGunKodlari: List<Int>,
        toplamGunlukDakika: Long,
        baslangicMillis: Long
    ) {
        val haftalikGun = seciliGunKodlari.size
        val tarihEtiketleri = gercekTarihEtiketleriniUret(baslangicMillis, seciliGunKodlari)
        val formatliSure = dakikayiFormatla(toplamGunlukDakika)

        // Daha önce tamamlanan videoları hariç tut, sadece kalan videoları yeni algoritmaya göre dağıt
        val durumHaritasi = dbHelper.tumDurumlariGetir()
        val kalanDersler = gelenDersler.filter { ders ->
            durumHaritasi[dersAnahtari(ders)] != ProgressDbHelper.DURUM_TAMAMLANDI
        }
        val planlanacakDersler = if (kalanDersler.isNotEmpty()) kalanDersler else gelenDersler

        ilerlemeGrafiginiGuncelle()

        if (seciliAlgoritma == "KARSILASTIR") {
            cardTasanIcerikler.visibility = View.VISIBLE

            val sptHam = sadeceBirHaftalikProgramHesaplaSPT(planlanacakDersler, haftalikGun, toplamGunlukDakika)
            val greedyHam = greedyLoadBalancingHesapla(planlanacakDersler, haftalikGun, toplamGunlukDakika)

            val sptGunler = tarihleriBagla(sptHam, haftalikGun, tarihEtiketleri)
            val greedyGunler = tarihleriBagla(greedyHam, haftalikGun, tarihEtiketleri)

            val sptYerlesenIds = sptGunler.flatMap { it.dersler }.map { dersAnahtari(it) }.toSet()
            val greedyYerlesenIds = greedyGunler.flatMap { it.dersler }.map { dersAnahtari(it) }.toSet()

            val sptTasanlar = planlanacakDersler.filter { !sptYerlesenIds.contains(dersAnahtari(it)) }
            val greedyTasanlar = planlanacakDersler.filter { !greedyYerlesenIds.contains(dersAnahtari(it)) }

            val sptSapma = ortalamaSapmaHesapla(sptGunler, toplamGunlukDakika)
            val greedySapma = ortalamaSapmaHesapla(greedyGunler, toplamGunlukDakika)

            val sptYukFarki = yukFarkiHesapla(sptGunler)
            val greedyYukFarki = yukFarkiHesapla(greedyGunler)

            tvPlanOzeti.text = "Karşılaştırmalı Takvim • Hedef: $formatliSure/gün ($haftalikGun gün)\n" +
                    "SPT -> Yerleşen: ${sptYerlesenIds.size}/${planlanacakDersler.size} | Sapma: ${String.format("%.1f", sptSapma)} dk | Yük Farkı: ${String.format("%.1f", sptYukFarki)} dk\n" +
                    "Greedy -> Yerleşen: ${greedyYerlesenIds.size}/${planlanacakDersler.size} | Sapma: ${String.format("%.1f", greedySapma)} dk | Yük Farkı: ${String.format("%.1f", greedyYukFarki)} dk"

            tvSptTasanlar.text = if (sptTasanlar.isEmpty()) {
                "SPT Taşan (0 video):\nTüm içerikler yerleşti."
            } else {
                val ornekler = sptTasanlar.take(3).joinToString("\n") { "• ${it.title} (${it.duration})" }
                val kalan = if (sptTasanlar.size > 3) "\n+${sptTasanlar.size - 3} video daha..." else ""
                "SPT Taşan (${sptTasanlar.size} video):\n$ornekler$kalan"
            }

            tvGreedyTasanlar.text = if (greedyTasanlar.isEmpty()) {
                "Greedy Taşan (0 video):\nTüm içerikler yerleşti."
            } else {
                val ornekler = greedyTasanlar.take(3).joinToString("\n") { "• ${it.title} (${it.duration})" }
                val kalan = if (greedyTasanlar.size > 3) "\n+${greedyTasanlar.size - 3} video daha..." else ""
                "Greedy Taşan (${greedyTasanlar.size} video):\n$ornekler$kalan"
            }

            recyclerViewTakvim.adapter = KarsilastirmaGunAdapter(sptGunler, greedyGunler)
            return
        }

        cardTasanIcerikler.visibility = View.GONE

        val baslangicZamani = System.nanoTime()
        val hamGunler = if (seciliAlgoritma == "SPT") {
            sadeceBirHaftalikProgramHesaplaSPT(planlanacakDersler, haftalikGun, toplamGunlukDakika)
        } else {
            greedyLoadBalancingHesapla(planlanacakDersler, haftalikGun, toplamGunlukDakika)
        }
        val gecenSureMs = (System.nanoTime() - baslangicZamani) / 1_000_000.0

        val tarihliGunler = tarihleriBagla(hamGunler, haftalikGun, tarihEtiketleri)
        val yerlesenVideoSayisi = tarihliGunler.sumOf { it.dersler.size }
        val ortalamaSapma = ortalamaSapmaHesapla(tarihliGunler, toplamGunlukDakika)
        val yukFarki = yukFarkiHesapla(tarihliGunler)

        SistemAnalizi.algoritmaSuresiKaydet(seciliAlgoritma, gecenSureMs, yerlesenVideoSayisi, planlanacakDersler.size)

        val yontemAdi = if (seciliAlgoritma == "SPT") "Yöntem 1: SPT (Kısa Önce)" else "Yöntem 2: Greedy Load Balancing"

        tvPlanOzeti.text = "$yontemAdi • Hedef: $formatliSure/gün ($haftalikGun gün)\n" +
                "Yerleşen: $yerlesenVideoSayisi/${planlanacakDersler.size} video | Ort. Sapma: ${String.format("%.1f", ortalamaSapma)} dk | " +
                "Yük Farkı: ${String.format("%.1f", yukFarki)} dk (${String.format("%.2f", gecenSureMs)} ms)"

        recyclerViewTakvim.adapter = TakvimGunKartAdapter(tarihliGunler, dbHelper) { videoKey, yeniDurum ->
            durumVeritabaninaKaydet(videoKey, yeniDurum)
        }

        val siraliVideoIdler = tarihliGunler.flatMap { it.dersler }.joinToString(",") { dersAnahtari(it) }
        val ilkGunIlkVideoId = tarihliGunler.firstOrNull { it.dersler.isNotEmpty() }
            ?.dersler?.firstOrNull()?.let { dersAnahtari(it) } ?: ""

        getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE).edit()
            .putString("planVideoSirasi", siraliVideoIdler)
            .putString("ilkGunIlkVideoId", ilkGunIlkVideoId)
            .putString("aktifAlgoritma", seciliAlgoritma)
            .apply()
    }

    private fun tarihleriBagla(
        hamGunler: List<GunlukPlan>,
        haftalikGun: Int,
        tarihEtiketleri: List<String>
    ): ArrayList<GunlukPlan> {
        val sonuc = ArrayList<GunlukPlan>()
        for (i in 0 until haftalikGun) {
            val tarih = if (i < tarihEtiketleri.size) tarihEtiketleri[i] else "${i + 1}. Gün"
            val mevcut = hamGunler.find { it.gunNumarasi == i + 1 }
            if (mevcut != null) {
                sonuc.add(mevcut.copy(tarihMetni = tarih))
            } else {
                sonuc.add(GunlukPlan(i + 1, "0 dk", ArrayList(), tarih))
            }
        }
        return sonuc
    }

    private fun ortalamaSapmaHesapla(gunler: List<GunlukPlan>, hedefDakika: Long): Double {
        if (gunler.isEmpty()) return 0.0
        return gunler.map { gun ->
            val gunDk = gun.dersler.sumOf { it.durationSeconds } / 60.0
            abs(hedefDakika - gunDk)
        }.average()
    }

    private fun yukFarkiHesapla(gunler: List<GunlukPlan>): Double {
        if (gunler.isEmpty()) return 0.0
        val sureler = gunler.map { gun -> gun.dersler.sumOf { it.durationSeconds } / 60.0 }
        return (sureler.maxOrNull() ?: 0.0) - (sureler.minOrNull() ?: 0.0)
    }

    // 1/3 Taşma Kuralı:
    // Mevcut toplam + yeni video günlük hedefi aşıyorsa, fazla kalan kısım günlük hedefin 1/3'ünden az veya eşitse eklenir.
    private fun gunIcineEklenebilirMi(mevcutSn: Long, dersSn: Long, hedefSn: Long): Boolean {
        val yeniToplam = mevcutSn + dersSn
        if (yeniToplam <= hedefSn) return true

        val tasmaSn = yeniToplam - hedefSn
        val izinVerilenMaxTasmaSn = hedefSn / 3
        return tasmaSn <= izinVerilenMaxTasmaSn
    }

    private fun sadeceBirHaftalikProgramHesaplaSPT(
        dersler: List<Lecture>,
        haftalikGunSayisi: Int,
        gunlukHedefDakika: Long
    ): ArrayList<GunlukPlan> {
        val gunlukHedefSaniye = gunlukHedefDakika * 60
        val buHaftaninGunleri = ArrayList<GunlukPlan>()
        val siraliDersler = dersler.sortedBy { it.durationSeconds }

        var suankiGunNo = 1
        var suankiGunSaniyesi = 0L
        var suankiGunDersleri = ArrayList<Lecture>()

        for (ders in siraliDersler) {
            if (suankiGunNo > haftalikGunSayisi) break
            val dersSaniyesi = ders.durationSeconds.toLong()

            if (gunIcineEklenebilirMi(suankiGunSaniyesi, dersSaniyesi, gunlukHedefSaniye)) {
                suankiGunDersleri.add(ders)
                suankiGunSaniyesi += dersSaniyesi
            } else {
                if (suankiGunDersleri.isNotEmpty()) {
                    val toplamDk = suankiGunSaniyesi / 60
                    buHaftaninGunleri.add(GunlukPlan(suankiGunNo, dakikayiFormatla(toplamDk), suankiGunDersleri))
                    suankiGunNo++
                }

                if (suankiGunNo > haftalikGunSayisi) break

                suankiGunDersleri = ArrayList()
                if (gunIcineEklenebilirMi(0L, dersSaniyesi, gunlukHedefSaniye)) {
                    suankiGunDersleri.add(ders)
                    suankiGunSaniyesi = dersSaniyesi
                } else {
                    suankiGunSaniyesi = 0L
                }
            }
        }

        if (suankiGunDersleri.isNotEmpty() && suankiGunNo <= haftalikGunSayisi) {
            val toplamDk = suankiGunSaniyesi / 60
            buHaftaninGunleri.add(GunlukPlan(suankiGunNo, dakikayiFormatla(toplamDk), suankiGunDersleri))
        }

        return buHaftaninGunleri
    }

    private fun greedyLoadBalancingHesapla(
        dersler: List<Lecture>,
        haftalikGunSayisi: Int,
        gunlukHedefDakika: Long
    ): ArrayList<GunlukPlan> {
        val gunlukHedefSaniye = gunlukHedefDakika * 60
        val gunListeleri = Array(haftalikGunSayisi) { ArrayList<Lecture>() }
        val gunToplamSaniyeleri = LongArray(haftalikGunSayisi) { 0L }

        for (ders in dersler) {
            val dersSaniyesi = ders.durationSeconds.toLong()
            var enDusukYukluGunIndex = -1
            var minSaniye = Long.MAX_VALUE

            for (i in 0 until haftalikGunSayisi) {
                if (gunIcineEklenebilirMi(gunToplamSaniyeleri[i], dersSaniyesi, gunlukHedefSaniye)) {
                    if (gunToplamSaniyeleri[i] < minSaniye) {
                        minSaniye = gunToplamSaniyeleri[i]
                        enDusukYukluGunIndex = i
                    }
                }
            }

            if (enDusukYukluGunIndex != -1) {
                gunListeleri[enDusukYukluGunIndex].add(ders)
                gunToplamSaniyeleri[enDusukYukluGunIndex] += dersSaniyesi
            }
        }

        val sonucGunler = ArrayList<GunlukPlan>()
        for (i in 0 until haftalikGunSayisi) {
            val toplamDk = gunToplamSaniyeleri[i] / 60
            sonucGunler.add(GunlukPlan(i + 1, dakikayiFormatla(toplamDk), gunListeleri[i]))
        }
        return sonucGunler
    }

    private fun planiKaydet(haftalikGun: Int, gunlukDk: Long, baslangicMillis: Long, seciliGunlerStr: String) {
        val sp = getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE)
        sp.edit()
            .putInt("haftalikGun", haftalikGun)
            .putLong("gunlukDk", gunlukDk)
            .putLong("baslangicMillis", baslangicMillis)
            .putString("seciliGunlerStr", seciliGunlerStr)
            .putString("aktifAlgoritma", seciliAlgoritma)
            .apply()
    }

    private fun kayitliPlaniYukle() {
        val sp = getSharedPreferences("PlanKayitlari", Context.MODE_PRIVATE)
        val gun = sp.getInt("haftalikGun", 0)
        val dk = sp.getLong("gunlukDk", 0L)
        val baslangicMillis = sp.getLong("baslangicMillis", System.currentTimeMillis())
        val gunlerStr = sp.getString("seciliGunlerStr", "") ?: ""

        if (gun > 0 && dk > 0L && gelenDersler.isNotEmpty()) {
            val seciliKodlar = if (gunlerStr.isNotEmpty()) {
                gunlerStr.split(",").mapNotNull { it.toIntOrNull() }
            } else {
                listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY).take(gun)
            }
            planiHesaplaVeGoster(seciliKodlar, dk, baslangicMillis)
        }
    }
}

class KarsilastirmaGunAdapter(
    private val sptGunler: List<GunlukPlan>,
    private val greedyGunler: List<GunlukPlan>
) : RecyclerView.Adapter<KarsilastirmaGunAdapter.KarsilastirmaViewHolder>() {

    class KarsilastirmaViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvBaslik: TextView = view.findViewById(R.id.tvKarsilastirmaGunBaslik)
        val tvSptSure: TextView = view.findViewById(R.id.tvSptGunSure)
        val tvSptVideolar: TextView = view.findViewById(R.id.tvSptGunVideolar)
        val tvGreedySure: TextView = view.findViewById(R.id.tvGreedyGunSure)
        val tvGreedyVideolar: TextView = view.findViewById(R.id.tvGreedyGunVideolar)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): KarsilastirmaViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_karsilastirma_gun, parent, false)
        return KarsilastirmaViewHolder(view)
    }

    override fun onBindViewHolder(holder: KarsilastirmaViewHolder, position: Int) {
        val sptGun = sptGunler[position]
        val greedyGun = greedyGunler[position]

        holder.tvBaslik.text = if (sptGun.tarihMetni.isNotEmpty()) {
            "${sptGun.gunNumarasi}. Gün • ${sptGun.tarihMetni}"
        } else {
            "${sptGun.gunNumarasi}. Gün"
        }

        holder.tvSptSure.text = "SPT: ${sptGun.toplamSureMetni} (${sptGun.dersler.size} video)"
        holder.tvSptVideolar.text = if (sptGun.dersler.isEmpty()) {
            "Atanan video yok"
        } else {
            sptGun.dersler.joinToString("\n") { "• ${it.title} (${it.duration})" }
        }

        holder.tvGreedySure.text = "Greedy: ${greedyGun.toplamSureMetni} (${greedyGun.dersler.size} video)"
        holder.tvGreedyVideolar.text = if (greedyGun.dersler.isEmpty()) {
            "Atanan video yok"
        } else {
            greedyGun.dersler.joinToString("\n") { "• ${it.title} (${it.duration})" }
        }
    }

    override fun getItemCount(): Int = minOf(sptGunler.size, greedyGunler.size)
}

class TakvimGunKartAdapter(
    private val gunler: List<GunlukPlan>,
    private val dbHelper: ProgressDbHelper,
    private val onDurumDegisti: (String, String) -> Unit
) : RecyclerView.Adapter<TakvimGunKartAdapter.GunViewHolder>() {

    class GunViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvGunBaslik: TextView = view.findViewById(R.id.tvGunBaslik)
        val tvGunSureRozeti: TextView = view.findViewById(R.id.tvGunSureRozeti)
        val layoutGunDersleri: LinearLayout = view.findViewById(R.id.layoutGunDersleri)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GunViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_takvim_gun, parent, false)
        return GunViewHolder(view)
    }

    override fun onBindViewHolder(holder: GunViewHolder, position: Int) {
        val gun = gunler[position]
        val context = holder.itemView.context

        holder.tvGunBaslik.text = if (gun.tarihMetni.isNotEmpty()) {
            "${gun.gunNumarasi}. Gün • ${gun.tarihMetni}"
        } else {
            "${gun.gunNumarasi}. Gün Programı"
        }
        holder.tvGunSureRozeti.text = "Toplam: ${gun.toplamSureMetni}"
        holder.layoutGunDersleri.removeAllViews()

        if (gun.dersler.isEmpty()) {
            val bosText = TextView(context).apply {
                text = "Bu gün için uygun sürede video atanmadı."
                textSize = 13f
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            }
            holder.layoutGunDersleri.addView(bosText)
        } else {
            for (ders in gun.dersler) {
                val videoKey = ders.youtubeVideoId.ifEmpty { ders.id }
                var mevcutDurum = dbHelper.durumGetir(videoKey)

                val satir = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(16, 12, 16, 12)
                    setBackgroundResource(R.drawable.bg_smoke_card)
                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    params.setMargins(0, 0, 0, 10)
                    layoutParams = params
                }

                val ustSatir = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val tvDersAdi = TextView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    text = ders.title
                    textSize = 13f
                    maxLines = 2
                }

                val tvSure = TextView(context).apply {
                    text = ders.duration
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, R.color.slate_primary))
                    setPadding(12, 0, 0, 0)
                }

                ustSatir.addView(tvDersAdi)
                ustSatir.addView(tvSure)

                val altButonSatiri = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 8, 0, 0)
                }

                val btnTamam = TextView(context).apply {
                    text = "✓ Tamamlandı"
                    textSize = 11f
                    setPadding(16, 8, 16, 8)
                }

                val btnErtele = TextView(context).apply {
                    text = "↷ Ertelendi"
                    textSize = 11f
                    setPadding(16, 8, 16, 8)
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.setMargins(12, 0, 0, 0)
                    layoutParams = lp
                }

                fun gorunumuGuncelle(durum: String) {
                    when (durum) {
                        ProgressDbHelper.DURUM_TAMAMLANDI -> {
                            tvDersAdi.paintFlags = tvDersAdi.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                            tvDersAdi.setTextColor(Color.parseColor("#64748B"))
                            btnTamam.setBackgroundColor(Color.parseColor("#16A34A"))
                            btnTamam.setTextColor(Color.WHITE)
                            btnErtele.setBackgroundColor(Color.parseColor("#E2E8F0"))
                            btnErtele.setTextColor(Color.parseColor("#334155"))
                        }
                        ProgressDbHelper.DURUM_ERTELENDI -> {
                            tvDersAdi.paintFlags = tvDersAdi.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                            tvDersAdi.setTextColor(Color.parseColor("#B45309"))
                            btnErtele.setBackgroundColor(Color.parseColor("#D97706"))
                            btnErtele.setTextColor(Color.WHITE)
                            btnTamam.setBackgroundColor(Color.parseColor("#E2E8F0"))
                            btnTamam.setTextColor(Color.parseColor("#334155"))
                        }
                        else -> {
                            tvDersAdi.paintFlags = tvDersAdi.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                            tvDersAdi.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                            btnTamam.setBackgroundColor(Color.parseColor("#E2E8F0"))
                            btnTamam.setTextColor(Color.parseColor("#334155"))
                            btnErtele.setBackgroundColor(Color.parseColor("#E2E8F0"))
                            btnErtele.setTextColor(Color.parseColor("#334155"))
                        }
                    }
                }

                gorunumuGuncelle(mevcutDurum)

                btnTamam.setOnClickListener {
                    mevcutDurum = if (mevcutDurum == ProgressDbHelper.DURUM_TAMAMLANDI) {
                        ProgressDbHelper.DURUM_BEKLIYOR
                    } else {
                        ProgressDbHelper.DURUM_TAMAMLANDI
                    }
                    gorunumuGuncelle(mevcutDurum)
                    onDurumDegisti(videoKey, mevcutDurum)
                }

                btnErtele.setOnClickListener {
                    mevcutDurum = if (mevcutDurum == ProgressDbHelper.DURUM_ERTELENDI) {
                        ProgressDbHelper.DURUM_BEKLIYOR
                    } else {
                        ProgressDbHelper.DURUM_ERTELENDI
                    }
                    gorunumuGuncelle(mevcutDurum)
                    onDurumDegisti(videoKey, mevcutDurum)
                }

                altButonSatiri.addView(btnTamam)
                altButonSatiri.addView(btnErtele)

                satir.addView(ustSatir)
                satir.addView(altButonSatiri)
                holder.layoutGunDersleri.addView(satir)
            }
        }
    }

    override fun getItemCount(): Int = gunler.size
}