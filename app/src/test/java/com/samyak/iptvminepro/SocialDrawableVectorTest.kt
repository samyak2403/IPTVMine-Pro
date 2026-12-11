package com.samyak.iptvminepro

import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SocialDrawableVectorTest {

    @Test
    fun `all social vector drawables fit AAPT2 string limit and parse cleanly in Compose PathParser`() {
        val drawablesDir = listOf(
            File("src/main/res/drawable"),
            File("app/src/main/res/drawable")
        ).firstOrNull { it.isDirectory }
            ?: error("Could not locate res/drawable directory from ${File(".").absolutePath}")

        val socialDrawables = listOf(
            "ic_instagram.xml",
            "ic_twitter.xml",
            "ic_facebook.xml",
            "ic_youtube.xml",
            "ic_tiktok.xml",
            "ic_web.xml",
            "ic_imdb.xml",
            "ic_wikipedia.xml",
            "ic_github.xml"
        )

        val pathDataRegex = Regex("""android:pathData="([^"]*)"""")

        for (fileName in socialDrawables) {
            val file = File(drawablesDir, fileName)
            assertTrue("Missing drawable: ${file.absolutePath}", file.isFile)

            val content = file.readText()
            val matches = pathDataRegex.findAll(content).toList()
            assertTrue("Expected at least one pathData in $fileName", matches.isNotEmpty())

            matches.forEachIndexed { index, match ->
                val pathData = match.groupValues[1]
                val utf8Bytes = pathData.toByteArray(Charsets.UTF_8).size
                assertTrue(
                    "$fileName path #$index exceeds AAPT2 32767-byte string limit ($utf8Bytes bytes)",
                    utf8Bytes < 32767
                )
                val nodes = PathParser().parsePathString(pathData).toNodes()
                assertTrue("$fileName path #$index produced no path nodes", nodes.isNotEmpty())
            }
        }
    }
}
