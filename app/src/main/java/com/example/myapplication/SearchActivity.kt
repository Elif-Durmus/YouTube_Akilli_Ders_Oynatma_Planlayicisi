package com.example.myapplication

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.volley.Request
import com.android.volley.toolbox.JsonArrayRequest
import com.android.volley.toolbox.Volley
import org.json.JSONArray
import java.net.URLEncoder

class SearchActivity : AppCompatActivity() {

    private lateinit var searchViewPage: SearchView
    private lateinit var recyclerViewSearchResults: RecyclerView
    private lateinit var btnBack: ImageButton

    private val displayedItems = ArrayList<Lecture>()
    private val itemTypes = ArrayList<String>() // "channel", "playlist", "video"
    private lateinit var adapter: LectureAdapter

    private val handler = Handler(Looper.getMainLooper())
    private var pendingSearchRunnable: Runnable? = null
    private var baseUrl: String = ""

    private var isShowingPlaylistVideos: Boolean = false
    private var selectedPlaylistId: String = ""
    private var selectedPlaylistTitle: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)

        btnBack = findViewById(R.id.btnBack)
        searchViewPage = findViewById(R.id.searchViewPage)
        recyclerViewSearchResults = findViewById(R.id.recyclerViewSearchResults)

        baseUrl = (intent.getStringExtra("BASE_URL") ?: "").trim()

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

        recyclerViewSearchResults.layoutManager = LinearLayoutManager(this)
        adapter = LectureAdapter(displayedItems) { clickedItem ->
            val index = displayedItems.indexOf(clickedItem)
            val tip = if (index in itemTypes.indices) itemTypes[index] else "video"

            if (isShowingPlaylistVideos || tip == "video") {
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
                selectedPlaylistId = clickedItem.id
                selectedPlaylistTitle = clickedItem.title.removePrefix("[Liste] ").trim()
                fetchPlaylistVideos(clickedItem.id)
            } else if (tip == "channel") {
                val kanalAdi = clickedItem.title.removePrefix("[Kanal] ").trim()
                searchViewPage.setQuery(kanalAdi, true)
            }
        }
        recyclerViewSearchResults.adapter = adapter

        searchViewPage.setIconifiedByDefault(false)
        searchViewPage.isIconified = false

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
                    val runnable = Runnable { universalSearch(query) }
                    pendingSearchRunnable = runnable
                    handler.postDelayed(runnable, 400L)
                } else if (query.isEmpty()) {
                    isShowingPlaylistVideos = false
                    displayedItems.clear()
                    itemTypes.clear()
                    adapter.notifyDataSetChanged()
                }
                return true
            }
        })
    }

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
                displayedItems.clear()
                itemTypes.clear()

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
                        displayedItems.add(
                            Lecture(
                                id = id,
                                title = title,
                                duration = duration,
                                durationSeconds = durationSec,
                                youtubeVideoId = videoId,
                                thumbnailUrl = thumb
                            )
                        )
                        itemTypes.add(tip)
                    }
                }
                adapter.notifyDataSetChanged()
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
                    displayedItems.clear()
                    displayedItems.addAll(list)
                    itemTypes.clear()
                    repeat(list.size) { itemTypes.add("video") }
                    adapter.notifyDataSetChanged()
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
        pendingSearchRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}