package io.github.amatsukiichika.iwaram.ui.browse

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * 从 `GET /user/{我}/friends` 的一页原始 JSON 里解析「已通过好友」与「待办好友请求」。
 *
 * 服务端对好友状态没有公开文档，字段命名/结构可能变化，所以在原始 JSON 上做启发式识别，
 * 而不是绑死某几个字段名：
 * - `results` 是好友边数组；每条边可带状态字段（布尔或 `status`/`state`/`type`/`kind`/`relation`
 *   文案），带 pending / request / awaiting / sent 语义的是待办，带 accepted / friend / approved
 *   语义或没有任何状态信息的是已通过；
 * - 页面对象上若另有数组字段（如 `pending` / `requests` / `outgoing` 等），整组按待办算；
 * - 账号 id 优先从嵌套账号对象取，且尽量避开 `myId`（自己），避免 `user`/`friend` 两侧都有对象时取错。
 *
 * 返回 null 表示缺少 `results` 数组（结构不符按失败处理，不能当成"没有好友"）。
 */
internal fun parseFriendPage(json: JsonObject, myId: String): ParsedFriendPage? {
    val results = json.get("results")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    val accepted = LinkedHashSet<String>()
    val pending = LinkedHashSet<String>()
    var edgeCount = 0
    for (el in results) {
        val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
        edgeCount++
        val id = friendEdgeAccountId(obj, myId) ?: continue
        if (jsonFriendEdgeIsPending(obj)) {
            pending.add(id)
        } else if (id !in pending) {
            accepted.add(id)
        }
    }
    // 页面对象上额外的待处理数组：整组按待办算（服务端可能把待处理请求单独放在顶层字段）。
    for ((key, value) in json.entrySet()) {
        if (key == "results" || !value.isJsonArray) continue
        if (!isPendingListKey(key)) continue
        for (el in value.asJsonArray) {
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val id = friendEdgeAccountId(obj, myId) ?: continue
            pending.add(id)
            accepted.remove(id)
        }
    }
    accepted.removeAll(pending)
    val totalCount = json.get("count")
        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
        ?.asInt
    return ParsedFriendPage(
        acceptedIds = accepted.toList(),
        pendingIds = pending.toList(),
        edgeCount = edgeCount,
        totalCount = totalCount
    )
}

/** 一页 `/friends` 的解析结果。 */
internal data class ParsedFriendPage(
    val acceptedIds: List<String>,
    val pendingIds: List<String>,
    /** `results` 里的边数（用于判断分页是否到底）。 */
    val edgeCount: Int,
    val totalCount: Int?
)

/**
 * 解析独立「待处理好友请求」端点的响应（纯函数，单测见 IwaraClientResponseTest）。
 *
 * 兼容三种形态：`{"results":[...]}` 分页对象、任意数组字段的分页对象、顶层就是数组；
 * 元素可能是完整好友边，也可能只是用户对象。返回 null 表示不是可识别的列表响应
 * （例如端点不存在返回的其它结构），调用方继续换下一个候选端点。
 */
internal fun parsePendingFriendIds(json: JsonElement, myId: String): List<String>? {
    val arrays = ArrayList<JsonArray>()
    when {
        json.isJsonArray -> arrays.add(json.asJsonArray)
        json.isJsonObject -> {
            val obj = json.asJsonObject
            val results = obj.get("results")
            if (results != null && results.isJsonArray) {
                arrays.add(results.asJsonArray)
            } else {
                val array = obj.entrySet().firstOrNull { it.value.isJsonArray }?.value?.asJsonArray
                if (array != null) arrays.add(array)
            }
        }
    }
    if (arrays.isEmpty()) return null
    val out = LinkedHashSet<String>()
    for (arr in arrays) {
        for (el in arr) {
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val id = friendEdgeAccountId(obj, myId) ?: continue
            if (id != myId) out.add(id)
        }
    }
    return out.toList()
}

private val PENDING_WORDS = listOf("pending", "request", "await", "waiting", "sent", "outgoing")

/** 额外数组字段是否表示待处理的好友请求。 */
private fun isPendingListKey(key: String): Boolean {
    val k = key.lowercase()
    return PENDING_WORDS.any { k.contains(it) }
}

/** 账号对象在边里的常见字段名（`friend` 优先：若是双向对象，另一侧才是对方）。 */
private val ACCOUNT_OBJECT_KEYS = listOf(
    "friend", "user", "follower", "requester", "recipient", "sender", "receiver",
    "target", "account", "from", "to", "other", "profile", "frienduser", "userinfo"
)

/** 边为扁平对象（无包装）时的账号 id 字段。 */
private val FLAT_ID_KEYS = listOf("friendId", "friend_id", "userId", "user_id", "targetId", "accountId", "id")

/**
 * 取一条好友边里的「对方」账号 id：先取嵌套账号对象，再取扁平 id 字段；
 * 有多个候选时优先选不等于 [myId] 的那个。
 */
internal fun friendEdgeAccountId(edge: JsonObject, myId: String): String? {
    val candidates = ArrayList<String>()
    for (key in ACCOUNT_OBJECT_KEYS) {
        val account = edge.entrySet().firstOrNull { it.key.equals(key, ignoreCase = true) }
            ?.value?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
        val id = account.get("id")?.let(::stringValue)
            ?: account.get("userId")?.let(::stringValue)
        if (!id.isNullOrBlank()) candidates.add(id)
    }
    if (candidates.isEmpty()) {
        for (key in FLAT_ID_KEYS) {
            val raw = edge.get(key)?.let(::stringValue) ?: continue
            if (raw.isNotBlank()) {
                candidates.add(raw)
                break
            }
        }
    }
    if (candidates.isEmpty()) return null
    return candidates.firstOrNull { it != myId } ?: candidates.first()
}

/**
 * 一条好友边是否表示「待办」（请求已发出、对方未通过）。
 * 无任何状态信息时返回 false（按已通过处理，保持旧响应兼容）。
 */
internal fun jsonFriendEdgeIsPending(edge: JsonObject): Boolean {
    var pending = false

    fun inspect(obj: JsonObject) {
        for ((key, value) in obj.entrySet()) {
            val k = key.lowercase()
            if (value.isJsonNull) {
                // 形如 acceptedAt: null：已通过时间还没写入 → 仍是待办。
                if (k.contains("accept") || k.contains("approv") || k.contains("confirm")) pending = true
                continue
            }
            if (!value.isJsonPrimitive) continue
            val primitive = value.asJsonPrimitive
            if (primitive.isBoolean) {
                val flag = primitive.asBoolean
                when {
                    k.contains("pending") || k.contains("request") || k.contains("await") || k.contains("waiting") -> {
                        if (flag) pending = true
                    }
                    k.contains("accept") || k.contains("approv") || k.contains("confirm") ||
                        k == "isfriend" || k == "friend" -> {
                        if (!flag) pending = true
                    }
                }
            } else if (primitive.isString && isStatusKey(k)) {
                val v = primitive.asString.lowercase()
                if (PENDING_WORDS.any { v.contains(it) }) pending = true
            }
        }
    }

    inspect(edge)
    // 再检查一层嵌套对象（跳过账号信息对象，降低无关字段误判）。
    for ((key, value) in edge.entrySet()) {
        if (!value.isJsonObject) continue
        if (ACCOUNT_OBJECT_KEYS.any { key.equals(it, ignoreCase = true) }) continue
        inspect(value.asJsonObject)
    }
    // 明确 pending 优先：宁可不当好友（不误授私密访问权），也不把待办错认成已通过。
    return pending
}

private fun isStatusKey(lowerKey: String): Boolean =
    lowerKey.contains("status") || lowerKey.contains("state") ||
        lowerKey.contains("type") || lowerKey.contains("kind") || lowerKey.contains("relation")

private fun stringValue(el: com.google.gson.JsonElement): String? =
    if (el.isJsonPrimitive && el.asJsonPrimitive.isString) el.asString else null

/**
 * 诊断用结构摘要：只输出字段名、类型与关系类字段的值，**绝不**输出 id、用户名、昵称、
 * 头像文件名等个人数据。用于设备端排查 `/friends` / `profile` 里待办状态的真实字段形态。
 */
internal fun diagnoseJsonStructure(label: String, json: JsonElement): List<String> {
    val out = ArrayList<String>()
    val root = json.takeIf { it.isJsonObject }?.asJsonObject
    if (root == null) {
        out.add("$label type=${jsonTypeName(json)}")
        return out
    }
    out.add("$label top=${summarizeKeys(root).take(230)}".take(280))
    root.get("results")?.takeIf { it.isJsonArray }?.asJsonArray?.let { results ->
        out.add("$label results n=${results.size()}".take(280))
        results.take(6).forEachIndexed { i, el ->
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEachIndexed
            out.add("$label e$i ${describeEdge(obj)}".take(280))
        }
    }
    for ((k, v) in root.entrySet()) {
        if (k == "results") continue
        if (v.isJsonArray) {
            out.add("$label array $k n=${v.asJsonArray.size()}".take(280))
            v.asJsonArray.firstOrNull { it.isJsonObject }?.asJsonObject?.let {
                out.add("$label $k[0] ${describeEdge(it)}".take(280))
            }
        } else if (v.isJsonObject) {
            out.add("$label obj $k keys=[${summarizeKeys(v.asJsonObject)}]".take(280))
            val rel = relationValues(v.asJsonObject)
            if (rel.isNotEmpty()) out.add("$label obj $k rel=[$rel]".take(280))
        }
    }
    return out
}

private fun summarizeKeys(obj: JsonObject): String =
    obj.entrySet().take(24).joinToString(",") { (k, v) ->
        "$k:${jsonTypeName(v)}" + if (v.isJsonArray) "(${v.asJsonArray.size()})" else ""
    }

private fun describeEdge(obj: JsonObject): String {
    val keys = obj.entrySet().take(24).joinToString(",") { it.key }
    val rel = relationValues(obj)
    val nested = obj.entrySet().filter { it.value.isJsonObject }.take(4).joinToString(";") { (k, v) ->
        "$k{${v.asJsonObject.entrySet().take(16).joinToString(",") { it.key }}}"
    }
    return "keys=[$keys] rel=[$rel] nested=[$nested]"
}

/** 关系类字符串只回显这些已知枚举词；其它字符串（可能是用户名等个人数据）只给长度。 */
private val RELATION_VALUE_WORDS = listOf(
    "pending", "request", "await", "waiting", "sent", "outgoing",
    "accepted", "approved", "accept", "approve", "confirm", "friend"
)

private fun relationValues(obj: JsonObject): String =
    obj.entrySet().mapNotNull { (k, v) ->
        if (!isRelationKey(k.lowercase())) return@mapNotNull null
        when {
            v.isJsonNull -> "$k=null"
            v.isJsonPrimitive && v.asJsonPrimitive.isBoolean -> "$k=${v.asBoolean}"
            v.isJsonPrimitive && v.asJsonPrimitive.isString -> {
                val lower = v.asString.lowercase()
                val word = RELATION_VALUE_WORDS.firstOrNull { lower == it || lower.contains(it) }
                "$k=${word ?: "str(${v.asString.length})"}"
            }
            v.isJsonPrimitive && v.asJsonPrimitive.isNumber -> "$k=${v.asNumber}"
            else -> "$k:${jsonTypeName(v)}"
        }
    }.joinToString(",")

private fun isRelationKey(kl: String): Boolean =
    kl == "friend" || kl == "isfriend" || listOf(
        "status", "state", "pending", "request", "accept", "approv", "confirm", "relation", "kind", "type", "await", "sent"
    ).any { kl.contains(it) }

private fun jsonTypeName(el: JsonElement): String = when {
    el.isJsonNull -> "null"
    el.isJsonArray -> "array"
    el.isJsonObject -> "object"
    el.isJsonPrimitive -> when {
        el.asJsonPrimitive.isBoolean -> "bool"
        el.asJsonPrimitive.isNumber -> "num"
        else -> "str"
    }
    else -> "?"
}
