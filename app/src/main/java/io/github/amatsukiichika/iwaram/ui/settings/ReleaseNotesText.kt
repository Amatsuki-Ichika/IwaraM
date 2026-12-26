package io.github.amatsukiichika.iwaram.ui.settings

/** 发布说明在弹窗里最多展示的字符数（GitHub Release 正文可能很长）。 */
internal const val RELEASE_NOTES_LIMIT = 400

private val FULL_IMAGE_LINK = Regex("""\[!\[[^\]]*]\([^)]*\)]\([^)]*\)""")
private val IMAGE = Regex("""!\[([^\]]*)]\([^)]*\)""")
private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
private val LINK_OR_IMAGE = Regex("""!?\[[^\]]*]\([^)]*\)""")
private val HEADING = Regex("""^#{1,6}\s+""")
private val QUOTE = Regex("""^>\s?""")
private val TOKEN_SEPARATORS = Regex("""[\s|·•/\-]+""")

/**
 * 把 GitHub Release 正文整理成弹窗可读的纯文本并截断：
 * 去掉整行的徽章 / 按钮图片链接（例如 shields.io 下载按钮），
 * 把 Markdown 标题、链接、加粗和行内代码还原为正文文字。
 * 空正文返回 null（不显示说明区）。
 */
internal fun formatReleaseNotes(body: String, limit: Int = RELEASE_NOTES_LIMIT): String? {
    val result = mutableListOf<String>()
    for (raw in body.lines()) {
        var line = raw.trim()
        if (line.isEmpty()) {
            if (result.isNotEmpty() && result.last().isNotEmpty()) result.add("")
            continue
        }
        // 只由图片（徽章 / 下载按钮）与链接与分隔符组成的行整行丢弃；普通文字或链接行保留。
        if (line.contains("![")) {
            val rest = line.replace(FULL_IMAGE_LINK, "").replace(LINK_OR_IMAGE, "").replace(TOKEN_SEPARATORS, "")
            if (rest.isEmpty()) continue
        }
        line = line.replace(HEADING, "").replace(QUOTE, "")
        line = line.replace(IMAGE, "\$1").replace(LINK, "\$1")
        line = line.replace("**", "").replace("__", "").replace("`", "")
        if (line.isNotEmpty()) result.add(line)
    }
    while (result.isNotEmpty() && result.last().isEmpty()) result.removeAt(result.lastIndex)
    val notes = result.joinToString("\n").trim()
    if (notes.isEmpty()) return null
    return if (notes.length > limit) notes.take(limit) + "…" else notes
}
