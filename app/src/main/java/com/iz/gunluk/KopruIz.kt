package com.iz.gunluk

import kopru.sync.Kopru
import kopru.sync.Kopru.isDeleted
import kopru.sync.Kopru.str
import kopru.sync.Kopru.upd
import kopru.sync.Table
import org.json.JSONArray
import org.json.JSONObject

/**
 * İz ↔ Köprü: yalnızca metin alanları gider (tarih, saat, başlık, metin, ruh hâli, etiketler).
 * Uyku ve enerji yalnızca Prefs.kopruMore açıksa gider. Gizli girdiler, sahte günlük ve medya/konum asla gönderilmez; sunucudan gelen değişiklik
 * yereldeki diğer alanlara (medya, konum, hava…) dokunmaz.
 */
object KopruIz : Table {
    override val path = "iz/entries"

    override fun active() = !Store.decoy && !Store.loadError

    private fun syncable(e: Entry) = !e.hidden && !e.isEmpty

    override suspend fun local(): List<JSONObject> = Store.entries.filter(::syncable).map { e ->
        JSONObject().put("id", e.id).put("created", e.created).put("updated", e.updated)
            .put("day", Kopru.dayStr(e.day)).put("time", e.time).put("title", e.title).put("body", e.body)
            .put("mood", e.mood ?: JSONObject.NULL).put("tags", JSONArray(e.tags)).put("source", "iz")
            .put("energy", if (Prefs.kopruMore && e.energy > 0) e.energy else JSONObject.NULL)
            .put("sleep", if (Prefs.kopruMore && e.sleep > 0) e.sleep else JSONObject.NULL)
    }

    override suspend fun apply(rows: List<JSONObject>) {
        for (r in rows) {
            val id = r.getString("id")
            val cur = Store.get(id)
            if (r.isDeleted()) {
                if (cur != null && syncable(cur) && cur.updated <= r.upd()) Store.delete(id)   // çöp kutusuna (30 gün)
                continue
            }
            if (cur != null && (!syncable(cur) && !cur.isEmpty || cur.updated >= r.upd())) continue
            val day = Kopru.dayOf(r.str("day")) ?: continue
            val base = cur ?: Entry(id = id, created = r.optLong("created").takeIf { it > 0 } ?: r.upd())
            Store.upsert(base.copy(
                updated = r.upd(), day = day, time = r.str("time").orEmpty(), title = r.str("title").orEmpty(),
                body = r.str("body").orEmpty(), mood = r.str("mood")?.ifBlank { null }, tags = Kopru.strings(r.str("tags")),
                energy = if (r.isNull("energy") || !r.has("energy")) base.energy else r.optInt("energy").coerceIn(0, 10),
                sleep = if (r.isNull("sleep") || !r.has("sleep")) base.sleep else r.optDouble("sleep").coerceIn(0.0, 24.0),
            ))
        }
    }
}
