package com.kienhoang.linguatap.lookup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoudaoDictionaryTest {
    private val serendipity =
        """
        {
          "input": "serendipity",
          "ec": {
            "word": [{
              "usphone": "ˌserənˈdɪpəti",
              "return-phrase": {"l": {"i": "serendipity"}},
              "trs": [{"tr": [{"l": {"i": ["n. 意外发现美好事物的运气，机缘巧合"]}}]}]
            }]
          },
          "simple": {"word": [{"usphone": "ˌserənˈdɪpəti", "return-phrase": "serendipity"}]},
          "blng_sents_part": {
            "sentence-pair": [
              {
                "sentence": "It was pure serendipity that we met.",
                "sentence-eng": "It was pure <b>serendipity</b> that we met.",
                "sentence-translation": "我们相遇纯属偶然。"
              },
              {
                "sentence": "The word serendipity was coined by Horace Walpole.",
                "sentence-eng": "The word <b>serendipity</b> was coined by Horace Walpole.",
                "sentence-translation": "serendipity 这个词是霍勒斯·沃波尔创造的。"
              },
              {
                "sentence": "A third example is not kept.",
                "sentence-eng": "A third <b>example</b> is not kept.",
                "sentence-translation": "第三个例子不会被保留。"
              }
            ]
          }
        }
        """.trimIndent()

    @Test
    fun parsesMeaningIpaAndTwoExamples() {
        val entry = parseYoudaoEntry(serendipity)
        assertNotNull(entry)
        entry!!
        assertEquals("serendipity", entry.word)
        assertEquals("/ˌserənˈdɪpəti/", entry.ipa)
        assertEquals("n.", entry.meanings.single().partOfSpeech)
        assertTrue(entry.meanings.single().meanings.single().contains("意外发现"))
        assertEquals(2, entry.examples.size)
        assertEquals("serendipity", entry.examples.first().highlight)
        assertEquals("我们相遇纯属偶然。", entry.examples.first().chinese)
    }

    @Test
    fun phraseFallsBackToWebTranslations() {
        val raw =
            """
            {
              "input": "a piece of cake",
              "simple": {"word": [{"return-phrase": "a piece of cake"}]},
              "web_trans": {"web-translation": [
                {"key": "a piece of cake", "trans": [{"value": "小菜一碟"}, {"value": "轻松的事"}]},
                {"key": "other", "trans": [{"value": "其他"}]}
              ]}
            }
            """.trimIndent()
        val entry = parseYoudaoEntry(raw)
        assertNotNull(entry)
        assertEquals("a piece of cake", entry!!.word)
        assertEquals(listOf("小菜一碟", "轻松的事"), entry.meanings.single().meanings)
        assertEquals("", entry.meanings.single().partOfSpeech)
        assertNull(entry.ipa)
    }

    @Test
    fun unknownInputHasNoEntry() {
        assertNull(parseYoudaoEntry("""{"input":"blah","meta":{}}"""))
        assertNull(parseYoudaoEntry("not json"))
    }

    @Test
    fun meaningLinesAndBracketsAreSplitCarefully() {
        assertEquals(
            listOf("最终的，最后的", "极限的"),
            parseDictionaryMeaningLine("adj. 最终的，最后的；极限的")?.second,
        )
        assertEquals(listOf("a", "b(c；d)", "e"), splitDictionaryMeanings("a；b(c；d)；e"))
        assertEquals("foo & <bar>", dictionaryPlainText("<b>foo</b> &amp; &lt;bar&gt;"))
        assertEquals("/word/", formatIpa("word"))
    }
}
