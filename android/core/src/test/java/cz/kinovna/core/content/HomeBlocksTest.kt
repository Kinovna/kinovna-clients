package cz.kinovna.core.content

import cz.kinovna.core.net.ApiFactory
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HomeBlocksTest {
    private fun parse(json: String): List<HomeBlock> =
        HomeBlock.parse(ApiFactory.json.parseToJsonElement(json).jsonArray.map { it.jsonObject })

    @Test
    fun `parses all known block types`() {
        val blocks = parse(
            """[
              {"id":"r","type":"row","title":"Pokračovat","style":"landscape","items":[{"item_id":"a","progress":0.4,"badge":"S1E2"}]},
              {"id":"g","type":"grid","title":"Mřížka","items":[{"item_id":"b"}]},
              {"id":"b","type":"banner","item_id":"a","text":"Novinka"},
              {"id":"f","type":"feature","item_id":"a","tags":["4K","Atmos"]},
              {"id":"c","type":"countdown","title":"Premiéra","at":"2026-12-24T18:00:00Z","ended_text":"Už běží"},
              {"id":"n","type":"notice","text":"Údržba v noci"}
            ]""",
        )
        assertEquals(listOf("r", "g", "b", "f", "c", "n"), blocks.map { it.id })
        val row = blocks[0] as HomeBlock.Row
        assertEquals(HomeBlock.RowStyle.LANDSCAPE, row.style)
        assertEquals(BlockItem("a", 0.4f, "S1E2"), row.items.single())
        assertEquals(listOf("4K", "Atmos"), (blocks[3] as HomeBlock.Feature).tags)
        assertEquals(Instant.parse("2026-12-24T18:00:00Z"), (blocks[4] as HomeBlock.Countdown).at)
    }

    @Test
    fun `unknown or malformed block is silently skipped`() {
        val blocks = parse(
            """[
              {"id":"x","type":"plugin_carousel","items":[]},
              {"id":"bad","type":"banner"},
              {"id":"c","type":"countdown","title":"T","at":"není datum"},
              {"type":"notice","text":"bez id"},
              {"id":"ok","type":"notice","text":"Ahoj"}
            ]""",
        )
        assertEquals(listOf("ok"), blocks.map { it.id })
    }

    @Test
    fun `row without a style is a poster row`() {
        val row = parse("""[{"id":"r","type":"row","title":"T","items":[]}]""").single() as HomeBlock.Row
        assertEquals(HomeBlock.RowStyle.POSTER, row.style)
        assertTrue(row.items.isEmpty())
    }

    @Test
    fun `image gets the server and an allowed width`() {
        assertEquals(
            "http://10.0.0.1:8096/api/v1/images/x?sig=s&w=400",
            ImageUrls.resolve("http://10.0.0.1:8096/", "/api/v1/images/x?sig=s", ImageUrls.POSTER_PHONE),
        )
        assertEquals(800, ImageUrls.snap(ImageUrls.POSTER_TV))
        assertEquals(1920, ImageUrls.snap(4000))
        assertEquals(null, ImageUrls.resolve("http://s/", null, 400))
    }

    @Test
    fun `row link to the library and a list, unknown shape is ignored`() {
        val row = parse("""[{"id":"r","type":"row","title":"Nové","items":[],"link":"/library?kind=movie&sort=added"}]""").single() as HomeBlock.Row
        assertEquals(HomeLink.Library("movie", "added"), row.link)
        assertEquals(HomeLink.ListDetail("abc"), HomeLink.parse("/lists/abc"))
        assertEquals(null, HomeLink.parse("/library?kind=person"))
        assertEquals(null, HomeLink.parse("/plugins/x"))
        assertEquals(null, HomeLink.parse(null))
    }
}
