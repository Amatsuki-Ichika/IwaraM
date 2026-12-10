package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 解析失败面板的主行分类。
 *
 * 回归点：私密错误串是**本地化**的，英文界面传的是 "This video is private; ..."，
 * 旧实现只认 `privateVideo` 和中文「私密」，英文用户会掉到通用的「无法获取播放地址」。
 */
class ResolveErrorKindTest {

    @Test
    fun `english and chinese private messages both classify as private`() {
        assertEquals(
            ResolveErrorKind.Private,
            resolveErrorKind(
                "This video is private; become friends with the author to watch it",
                hasExternal = false
            )
        )
        assertEquals(
            ResolveErrorKind.Private,
            resolveErrorKind("该视频为私密，需与作者成为好友后才能播放", hasExternal = false)
        )
        assertEquals(ResolveErrorKind.Private, resolveErrorKind("privateVideo", hasExternal = false))
    }

    @Test
    fun `an external entry always wins because retrying cannot help`() {
        assertEquals(
            ResolveErrorKind.Embedded,
            resolveErrorKind("This video is private; ...", hasExternal = true)
        )
        assertEquals(ResolveErrorKind.Embedded, resolveErrorKind("embed", hasExternal = false))
    }

    @Test
    fun `other failures stay generic`() {
        assertEquals(ResolveErrorKind.Generic, resolveErrorKind("网络异常", hasExternal = false))
        assertEquals(
            ResolveErrorKind.Generic,
            resolveErrorKind("This video has no playable file", hasExternal = false)
        )
    }
}
