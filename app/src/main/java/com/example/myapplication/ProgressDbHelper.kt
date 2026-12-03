package com.example.myapplication

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ProgressDbHelper(context: Context) :
    SQLiteOpenHelper(context, "CalismaIlerleme.db", null, 1) {

    companion object {
        const val DURUM_BEKLIYOR = "BEKLIYOR"
        const val DURUM_TAMAMLANDI = "TAMAMLANDI"
        const val DURUM_ERTELENDI = "ERTELENDI"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE video_durumlari (
                video_key TEXT PRIMARY KEY,
                durum TEXT NOT NULL,
                guncelleme_zamani INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS video_durumlari")
        onCreate(db)
    }

    fun durumKaydet(videoKey: String, durum: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("video_key", videoKey)
            put("durum", durum)
            put("guncelleme_zamani", System.currentTimeMillis())
        }
        db.insertWithOnConflict("video_durumlari", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun durumGetir(videoKey: String): String {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT durum FROM video_durumlari WHERE video_key = ?",
            arrayOf(videoKey)
        )
        var sonuc = DURUM_BEKLIYOR
        if (cursor.moveToFirst()) {
            sonuc = cursor.getString(0)
        }
        cursor.close()
        return sonuc
    }

    fun tumDurumlariGetir(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT video_key, durum FROM video_durumlari", null)
        while (cursor.moveToNext()) {
            map[cursor.getString(0)] = cursor.getString(1)
        }
        cursor.close()
        return map
    }
}