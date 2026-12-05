package top.honorhook.ui.cleaner

import org.json.JSONArray
import org.json.JSONObject

/** 扫描快照的落盘格式（filesDir/toolbox/cleaner/scan-*.json）。 */
object SnapshotCodec {

    const val FORMAT_VERSION = 1

    fun encode(snapshot: ScanSnapshot): String {
        val units = JSONArray()
        snapshot.units.forEach { u ->
            units.put(
                JSONObject()
                    .put("id", u.id)
                    .put("kind", u.kind.name)
                    .put("packageName", u.packageName ?: JSONObject.NULL)
                    .put("label", u.label)
                    .put("roots", JSONArray(u.roots))
            )
        }
        val items = JSONArray()
        snapshot.items.forEach { i ->
            items.put(
                JSONObject()
                    .put("path", i.path)
                    .put("unitId", i.unitId)
                    .put("ruleId", i.ruleId)
                    .put("level", i.level.name)
                    .put("bytes", i.bytes)
                    .put("mtimeMs", i.mtimeMs)
                    .put("fileCount", i.fileCount)
                    .put("isDir", i.isDir)
            )
        }
        return JSONObject()
            .put("format", FORMAT_VERSION)
            .put("startedAt", snapshot.startedAt)
            .put("finishedAt", snapshot.finishedAt)
            .put("cancelled", snapshot.cancelled)
            .put("ruleSetVersion", snapshot.ruleSetVersion)
            .put("units", units)
            .put("items", items)
            .put("failedRoots", JSONArray(snapshot.failedRoots))
            .put("heldDeletedBytes", snapshot.heldDeletedBytes)
            .put("heldDeletedCount", snapshot.heldDeletedCount)
            .toString()
    }

    fun decode(text: String): ScanSnapshot? = runCatching {
        val o = JSONObject(text)
        // 格式版本对不上直接当没有快照：宁可重扫，也不要把旧字段结构当新结构读。
        if (o.optInt("format", -1) != FORMAT_VERSION) return null
        val unitsArr = o.getJSONArray("units")
        val units = (0 until unitsArr.length()).map { idx ->
            val u = unitsArr.getJSONObject(idx)
            ScanUnit(
                id = u.getString("id"),
                kind = UnitKind.valueOf(u.getString("kind")),
                packageName = if (u.isNull("packageName")) null else u.getString("packageName"),
                label = u.getString("label"),
                roots = u.getJSONArray("roots").let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                },
            )
        }
        val itemsArr = o.getJSONArray("items")
        val items = (0 until itemsArr.length()).map { idx ->
            val i = itemsArr.getJSONObject(idx)
            CleanItem(
                path = i.getString("path"),
                unitId = i.getString("unitId"),
                ruleId = i.getString("ruleId"),
                level = Level.valueOf(i.getString("level")),
                bytes = i.getLong("bytes"),
                mtimeMs = i.optLong("mtimeMs", 0L),
                fileCount = i.optInt("fileCount", 0),
                isDir = i.optBoolean("isDir", false),
            )
        }
        ScanSnapshot(
            startedAt = o.getLong("startedAt"),
            finishedAt = o.optLong("finishedAt", 0L),
            cancelled = o.optBoolean("cancelled", false),
            ruleSetVersion = o.optString("ruleSetVersion", "unknown"),
            units = units,
            items = items,
            failedRoots = o.optJSONArray("failedRoots")?.let { arr ->
                (0 until arr.length()).mapNotNull { runCatching { arr.getString(it) }.getOrNull() }
            } ?: emptyList(),
            heldDeletedBytes = o.optLong("heldDeletedBytes", 0L),
            heldDeletedCount = o.optInt("heldDeletedCount", 0),
        )
    }.getOrNull()
}
