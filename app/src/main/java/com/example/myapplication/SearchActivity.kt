package com.example.myapplication

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.volley.Request
import com.android.volley.toolbox.JsonArrayRequest
import com.android.volley.toolbox.Volley
import java.net.URLEncoder
import java.text.Collator
import java.util.Locale

class SearchActivity : AppCompatActivity() {

    // Arayüz bileşenleri
    private lateinit var searchViewPage: SearchView
    private lateinit var recyclerViewSearchResults: RecyclerView
    private lateinit var btnBack: ImageButton
    private lateinit var btnFilterSort: ImageButton

    // Ham arama sonuçları (API'den gelen orijinal liste ve türleri)
    private val allItems = ArrayList<Lecture>()
    private val allItemTypes = ArrayList<String>()

    // Ekranda gösterilen filtrelenmiş/sıralanmış liste ve türleri
    private val displayedItems = ArrayList<Lecture>()
    private val itemTypes = ArrayList<String>() // "channel", "playlist", "video"
    private lateinit var adapter: LectureAdapter

    // Arama yazarken istekleri geciktirmek (debounce) için kullanılan yapı
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSearchRunnable: Runnable? = null
    private var baseUrl: String = ""

    // Seçili filtre/sıralama menü kimliği (yeni aramalarda da korunur)
    private var currentSortOrFilterId: Int = R.id.filter_show_all

    // Oynatma listesi detay görünümü durum bilgileri
    private var isShowingPlaylistVideos: Boolean = false
    private var selectedPlaylistId: String = ""
    private var selectedPlaylistTitle: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)

        // XML'deki bileşenleri bağla
        btnBack = findViewById(R.id.btnBack)
        btnFilterSort = findViewById(R.id.btnFilterSort)
        searchViewPage = findViewById(R.id.searchViewPage)
        recyclerViewSearchResults = findViewById(R.id.recyclerViewSearchResults)

        // Önceki ekrandan gelen sunucu adresini al
        baseUrl = (intent.getStringExtra("BASE_URL") ?: "").trim()

        // Geri butonu: liste videolarındaysa arama sonuçlarına dön, değilse ekranı kapat
        btnBack.setOnClickListener {
            if (isShowingPlaylistVideos) {
                isShowingPlaylistVideos = false
                val q = searchViewPage.query?.toString()?.trim().orEmpty()
                if (q.isNotEmpty()) {
                    universalSearch(q)
                } else {
                    finish()
                }
            } else {
                finish()
            }
        }

        // Sağ üstteki filtre ve sıralama menüsünü aç
        btnFilterSort.setOnClickListener { view ->
            showFilterSortMenu(view)
        }

        // RecyclerView ve tıklama davranışlarını ayarla
        recyclerViewSearchResults.layoutManager = LinearLayoutManager(this)
        adapter = LectureAdapter(displayedItems) { clickedItem ->
            val index = displayedItems.indexOf(clickedItem)
            val tip = if (index in itemTypes.indices) itemTypes[index] else "video"

            if (isShowingPlaylistVideos || tip == "video") {
                // Seçilen videoyu önceki ekrana sonuç olarak gönder
                val resultIntent = Intent().apply {
                    putExtra("SELECTED_PLAYLIST_ID", selectedPlaylistId)
                    putExtra("SELECTED_PLAYLIST_TITLE", selectedPlaylistTitle)
                    if (isShowingPlaylistVideos) {
                        putExtra("PLAYLIST_VIDEOS", ArrayList(displayedItems))
                    }
                    putExtra("SELECTED_VIDEO_ID", clickedItem.youtubeVideoId)
                    putExtra("SELECTED_TITLE", clickedItem.title)
                    putExtra("SELECTED_DURATION", clickedItem.duration)
                    putExtra("SELECTED_DURATION_SECONDS", clickedItem.durationSeconds)
                    putExtra("SELECTED_THUMB", clickedItem.thumbnailUrl)
                }
                setResult(Activity.RESULT_OK, resultIntent)
                finish()
            } else if (tip == "playlist") {
                // Oynatma listesine tıklandıysa içindeki videoları getir
                selectedPlaylistId = clickedItem.id
                selectedPlaylistTitle = clickedItem.title.removePrefix("[Liste] ").trim()
                fetchPlaylistVideos(clickedItem.id)
            } else if (tip == "channel") {
                // Kanala tıklandıysa kanal adıyla doğrudan arama başlat
                val kanalAdi = clickedItem.title.removePrefix("[Kanal] ").trim()
                searchViewPage.setQuery(kanalAdi, true)
            }
        }
        recyclerViewSearchResults.adapter = adapter

        // Arama kutusunu varsayılan olarak açık ve odaklanabilir tut
        searchViewPage.setIconifiedByDefault(false)
        searchViewPage.isIconified = false

        // Arama metni gönderildiğinde ve değiştikçe tetiklenen dinleyici
        searchViewPage.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                pendingSearchRunnable?.let { handler.removeCallbacks(it) }
                val trimmed = query.orEmpty().trim()
                if (trimmed.isNotEmpty()) {
                    universalSearch(trimmed)
                }
                searchViewPage.clearFocus()
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                val query = newText.orEmpty().trim()
                pendingSearchRunnable?.let { handler.removeCallbacks(it) }
                if (query.length >= 2) {
                    // Kısa gecikmeyle (400 ms) gereksiz API isteklerini önle
                    val runnable = Runnable { universalSearch(query) }
                    pendingSearchRunnable = runnable
                    handler.postDelayed(runnable, 400L)
                } else if (query.isEmpty()) {
                    // Arama kutusu boşaltılırsa listeleri temizle
                    isShowingPlaylistVideos = false
                    allItems.clear()
                    allItemTypes.clear()
                    displayedItems.clear()
                    itemTypes.clear()
                    adapter.notifyDataSetChanged()
                }
                return true
            }
        })
    }

    // Sıralama ve filtreleme PopupMenu'sunu oluşturup gösterir
    private fun showFilterSortMenu(anchorView: android.view.View) {
        val popup = PopupMenu(this, anchorView)
        popup.menuInflater.inflate(R.menu.menu_search_filter, popup.menu)

        popup.setOnMenuItemClickListener { item ->
            currentSortOrFilterId = item.itemId
            applyFilterAndSort()
            true
        }
        popup.show()
    }

    // Seçili sıralama/filtreye göre displayedItems ve itemTypes listelerini günceller
    private fun applyFilterAndSort() {
        // Her öğeyi (Lecture + itemType) birlikte işlemek için eşleştir
        val combinedList = allItems.indices.map { idx ->
            Pair(allItems[idx], allItemTypes.getOrElse(idx) { "video" })
        }

        val trCollator = Collator.getInstance(Locale("tr", "TR"))

        val processedList: List<Pair<Lecture, String>> = when (currentSortOrFilterId) {
            R.id.sort_az -> {
                combinedList.sortedWith(compareBy(trCollator) { it.first.title })
            }
            R.id.sort_za -> {
                combinedList.sortedWith(compareByDescending(trCollator) { it.first.title })
            }
            R.id.sort_duration_asc -> {
                // Süreye göre kısadan uzuna sıralama (SPT yaklaşımı)
                combinedList.sortedBy { it.first.durationSeconds }
            }
            R.id.sort_duration_desc -> {
                // Süreye göre uzundan kısaya sıralama
                combinedList.sortedByDescending { it.first.durationSeconds }
            }
            R.id.filter_playlists_only -> {
                // Yalnızca oynatma listelerini filtrele
                combinedList.filter { it.second.equals("playlist", ignoreCase = true) }
            }
            R.id.filter_show_all -> {
                // Sunucudan gelen varsayılan sırayı koru
                combinedList
            }
            else -> combinedList
        }

        displayedItems.clear()
        itemTypes.clear()
        for ((lecture, tip) in processedList) {
            displayedItems.add(lecture)
            itemTypes.add(tip)
        }
        adapter.notifyDataSetChanged()
    }

    // Backend üzerinden genel arama yapar ve sonuçları listelere aktarır
    private fun universalSearch(query: String) {
        if (baseUrl.isBlank()) {
            Toast.makeText(this, "Sunucu adresi boş.", Toast.LENGTH_SHORT).show()
            return
        }

        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "${baseUrl.trimEnd('/')}/api/universal-search?q=$encoded"

        val request = object : JsonArrayRequest(
            Request.Method.GET,
            url,
            null,
            { response ->
                isShowingPlaylistVideos = false
                allItems.clear()
                allItemTypes.clear()

                for (i in 0 until response.length()) {
                    val obj = response.optJSONObject(i) ?: continue
                    val tip = obj.optString("item_type", "video")
                    val id = obj.optString("id", "")
                    val title = obj.optString("title", "")
                    val duration = obj.optString("duration", "00:00")
                    val durationSec = obj.optInt("duration_seconds", 0)
                    val videoId = obj.optString("youtube_video_id", "")
                    val thumb = obj.optString("thumbnail_url", "")

                    if (id.isNotEmpty() && title.isNotEmpty()) {
                        allItems.add(
                            Lecture(
                                id = id,
                                title = title,
                                duration = duration,
                                durationSeconds = durationSec,
                                youtubeVideoId = videoId,
                                thumbnailUrl = thumb
                            )
                        )
                        allItemTypes.add(tip)
                    }
                }

                // Yeni sonuç geldiğinde aktif filtre/sıralamayı uygula
                applyFilterAndSort()
            },
            { error ->
                val code = error.networkResponse?.statusCode
                Toast.makeText(this, "Arama hatası (${code ?: "bağlantı"})", Toast.LENGTH_SHORT).show()
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> =
                hashMapOf("ngrok-skip-browser-warning" to "true")
        }

        Volley.newRequestQueue(this).add(request)
    }

    // Seçilen oynatma listesine ait videoları sunucudan çeker
    private fun fetchPlaylistVideos(playlistId: String) {
        if (baseUrl.isBlank()) return

        val encodedId = URLEncoder.encode(playlistId, "UTF-8")
        val url = "${baseUrl.trimEnd('/')}/api/lectures?course=$encodedId&refresh=false"

        val request = object : JsonArrayRequest(
            Request.Method.GET,
            url,
            null,
            { response ->
                val list = ArrayList<Lecture>()
                for (i in 0 until response.length()) {
                    val obj = response.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    val videoId = obj.optString("youtube_video_id", id)
                    val title = obj.optString("title", "")
                    val duration = obj.optString("duration", "00:00")
                    val durationSec = obj.optInt("duration_seconds", 0)
                    val thumb = obj.optString("thumbnail_url", "")
                    if (videoId.isNotEmpty() && title.isNotEmpty()) {
                        list.add(
                            Lecture(
                                id = id.ifEmpty { videoId },
                                title = title,
                                duration = duration,
                                durationSeconds = durationSec,
                                youtubeVideoId = videoId,
                                thumbnailUrl = thumb
                            )
                        )
                    }
                }

                if (list.isEmpty()) {
                    Toast.makeText(this, "Listede video bulunamadı.", Toast.LENGTH_SHORT).show()
                } else {
                    isShowingPlaylistVideos = true
                    allItems.clear()
                    allItems.addAll(list)
                    allItemTypes.clear()
                    repeat(list.size) { allItemTypes.add("video") }
                    applyFilterAndSort()
                }
            },
            {
                Toast.makeText(this, "Liste videoları yüklenemedi.", Toast.LENGTH_SHORT).show()
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> =
                hashMapOf("ngrok-skip-browser-warning" to "true")
        }

        Volley.newRequestQueue(this).add(request)
    }

    override fun onDestroy() {
        // Aktivite kapanırken bekleyen gecikmeli arama görevini iptal et
        pendingSearchRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}