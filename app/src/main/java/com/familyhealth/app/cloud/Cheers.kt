package com.familyhealth.app.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/**
 * A like, a 加油 or a 豚豚 sticker one family member sent to another's check-in.
 * Only check-ins the owner shows the family can be cheered; the database checks that too.
 */
data class Cheer(
    val id: Long,
    val fromUser: String,
    val toUser: String,
    val day: LocalDate,
    val habitId: String,
    val kind: String,
    val meta: JSONObject,
    val seen: Boolean,
    val createdAt: Instant,
) {
    /** The check-in's name, saved with the cheer so a notification can say it. */
    val itemName: String get() = meta.optString("name")

    /** "妈妈为你的「散步」加油 💪", for the 今天 page and notifications. */
    fun sentence(who: String): String {
        val item = itemName.ifBlank { "打卡" }
        return when (kind) {
            LIKE -> "${who}给你的「$item」点了赞 ❤️"
            CHEER -> "${who}为你的「$item」加油 💪"
            else -> "${who}给你的「$item」送了个豚豚贴纸"
        }
    }

    companion object {
        const val LIKE = "like"
        const val CHEER = "cheer"
        const val STICKER = "sticker"
    }
}

/** Key of one check-in: whose, which day, which item. */
data class CheckKey(val userId: String, val day: LocalDate, val habitId: String)

val Cheer.key get() = CheckKey(toUser, day, habitId)

private fun parseCheer(o: JSONObject) = Cheer(
    id = o.getLong("id"),
    fromUser = o.getString("from_user"),
    toUser = o.getString("to_user"),
    day = LocalDate.parse(o.getString("day")),
    habitId = o.getString("habit_id"),
    kind = o.optString("kind"),
    meta = o.optJSONObject("meta") ?: JSONObject(),
    seen = !o.isNull("seen_at"),
    createdAt = runCatching { java.time.OffsetDateTime.parse(o.getString("created_at")).toInstant() }.getOrDefault(Instant.now()),
)

private fun parseCheers(text: String): List<Cheer> {
    val arr = JSONArray(text)
    return (0 until arr.length()).map { parseCheer(arr.getJSONObject(it)) }
}

/** Everyone's cheers in the family from [from] to [to] (inclusive). */
suspend fun Cloud.cheers(from: LocalDate, to: LocalDate = from): List<Cheer> {
    val f = familyNow ?: return emptyList()
    return parseCheers(rest("GET", "/rest/v1/cheers?family_id=eq.${f.id}&day=gte.$from&day=lte.$to&order=id.asc&limit=500"))
}

/** Cheers sent to me after [afterId], oldest first, for notifications and the 今天 page. */
suspend fun Cloud.cheersToMe(afterId: Long = 0, since: LocalDate? = null): List<Cheer> {
    val uid = userId ?: return emptyList()
    val day = since?.let { "&day=gte.$it" }.orEmpty()
    return parseCheers(rest("GET", "/rest/v1/cheers?to_user=eq.$uid&id=gt.$afterId$day&order=id.asc&limit=50"))
}

/**
 * Sends a cheer to [check]. A second like or 加油 on the same check-in is ignored.
 * [meta] carries the sticker for stickers; the item's name is always added.
 */
suspend fun Cloud.sendCheer(check: SharedCheck, kind: String, meta: JSONObject = JSONObject()) {
    val f = familyNow ?: throw CloudException("还没加入家庭")
    val uid = userId ?: throw CloudException("请先登录")
    val row = JSONObject()
        .put("family_id", f.id).put("from_user", uid).put("to_user", check.userId)
        .put("day", check.day.toString()).put("habit_id", check.habitId).put("kind", kind)
        .put("meta", JSONObject(meta.toString()).put("name", check.name))
    try {
        rest("POST", "/rest/v1/cheers", row.toString())
    } catch (e: CloudException) {
        // 409: this like or 加油 is already there (a double tap or another phone), which is fine.
        if (e.code != 409) throw e
    }
}

/** Takes back my like or 加油 on a check-in. */
suspend fun Cloud.takeBackCheer(key: CheckKey, kind: String) {
    val uid = userId ?: return
    rest("DELETE", "/rest/v1/cheers?from_user=eq.$uid&to_user=eq.${key.userId}&day=eq.${key.day}&habit_id=eq.${key.habitId}&kind=eq.$kind")
}

/** Marks cheers sent to me as seen, so the 今天 page stops showing them. */
suspend fun Cloud.markCheersSeen(ids: List<Long>) {
    if (ids.isEmpty()) return
    val uid = userId ?: return
    rest(
        "PATCH", "/rest/v1/cheers?to_user=eq.$uid&id=in.(${ids.joinToString(",")})",
        JSONObject().put("seen_at", Instant.now().toString()).toString(),
    )
}
