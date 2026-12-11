package shifa.doctor.ui.twin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import shifa.doctor.data.model.TwinRegion
import shifa.doctor.ui.theme.ShifaColors
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwinBody3dTest {
    private val stage = listOf(ShifaColors.Bg.Surface, ShifaColors.Bg.Canvas)

    private fun scene(
        layer: TwinLayer = TwinLayer.Organs,
        selected: String? = null,
        reset: Int = 0,
        female: Boolean = false,
    ) = twinScene(
        layer,
        { key ->
            when (key) {
                "HEART_CIRCULATION" -> TwinRegion.ATTENTION
                "LUNGS", "AORTA" -> TwinRegion.INFO
                else -> TwinRegion.NONE
            }
        },
        selected,
        stage,
        reset,
        female,
    )

    @Test
    fun `the scene names the view, the lit groups of that view and the chosen one`() {
        val organs = Json.parseToJsonElement(scene(selected = "LUNGS").json).jsonObject
        assertEquals("organs", organs.getValue("layer").jsonPrimitive.content)
        assertEquals("LUNGS", organs.getValue("selected").jsonPrimitive.content)
        val status = organs.getValue("status").jsonObject
        assertEquals(setOf("HEART_CIRCULATION", "LUNGS"), status.keys)
        assertEquals("ATTENTION", status.getValue("HEART_CIRCULATION").jsonPrimitive.content)
        assertEquals(
            listOf("#ffffff", "#f2f3f2"),
            organs.getValue("background").jsonArray.map { it.jsonPrimitive.content },
        )
        assertTrue(
            organs.getValue("colors").jsonObject.values.all { it.jsonPrimitive.content.matches(Regex("#[0-9a-f]{6}")) },
        )

        val vessels = Json.parseToJsonElement(scene(TwinLayer.Vessels).json).jsonObject
        assertEquals(setOf("AORTA"), vessels.getValue("status").jsonObject.keys)
        assertNull(vessels["selected"])
    }

    @Test
    fun `a scene asks for its own file with the skin and the bones around it`() {
        assertEquals(listOf("skin", "skeleton", "organs"), scene().files)
        assertEquals(listOf("skin", "skeleton"), scene(TwinLayer.Skeleton).files)
        assertEquals(listOf("skin"), scene(TwinLayer.Skin).files)
        assertEquals(scene(), scene())
        assertFalse(scene() == scene(reset = 1))
    }

    @Test
    fun `every view has its model file and every group of a file is a place of the twin`() {
        assertTrue(File("src/commonMain/composeResources/${TwinScene.VIEWER}").length() > 0)
        val bodies = listOf(false, true)
        bodies.flatMap { female -> TwinLayer.entries.map { female to it } }.forEach { (female, layer) ->
            val file =
                File("src/commonMain/composeResources/" + scene(layer, female = female).path(layer.name.lowercase()))
            assertTrue(file.length() > 0, file.path)
            // The model's groups are named in the file's JSON part.
            val names =
                Regex(
                    "\"name\":\"([A-Z_]+)\"",
                ).findAll(file.readBytes().decodeToString()).map { it.groupValues[1] }.toSet()
            assertTrue(names.isNotEmpty(), file.path)
            val unknown = names.filter { it != "REST" && BodyRegion.of(it) == null }
            assertEquals(emptyList(), unknown, file.path)
            // Every group the still figure offers for this view can be tapped on the live body too.
            val missing = BodyRegion.onFigure(layer).map { it.key }.filter { it !in names }
            assertEquals(emptyList(), missing, file.path)
            // TWIN-09: only the female body has the breast and no part of the male one.
            if (layer == TwinLayer.Organs) assertEquals(female, "BREAST" in names, file.path)
        }
    }

    @Test
    fun `a female twin reads its files from the female body's folder and is another scene`() {
        assertEquals("files/twin3d/organs.glb", scene().path("organs"))
        assertEquals("files/twin3d/female/organs.glb", scene(female = true).path("organs"))
        assertFalse(scene() == scene(female = true))
        val page = Page()
        page.bridge.show(scene(female = true))
        page.bridge.message("ready")
        assertEquals(listOf("skin", "skeleton", "organs").map { "files/twin3d/female/$it.glb" }, page.reads)
    }

    private class Page {
        val ran = mutableListOf<String>()
        val reads = mutableListOf<String>()
        val selected = mutableListOf<String>()
        val live = mutableListOf<Boolean>()
        var fail: String? = null
        val bridge =
            TwinBodyBridge(
                run = { ran += it },
                read = { name, done ->
                    reads += name
                    done(if (name == fail) null else byteArrayOf(1, 2, 3))
                },
                onSelect = { selected += it },
                onLive = { live += it },
            )
    }

    @Test
    fun `the bridge waits for the page, hands over each file once and then the state`() {
        val page = Page()
        page.bridge.show(scene())
        assertTrue(page.ran.isEmpty())

        page.bridge.message("ready")
        assertEquals(listOf("skin", "skeleton", "organs").map { "files/twin3d/$it.glb" }, page.reads)
        assertEquals("window.twin.provide('skin','b64:AQID')", page.ran.first())
        assertTrue(page.ran.last().startsWith("window.twin.setState({"))
        assertTrue(page.live.isEmpty())

        page.bridge.message("loaded:skin")
        assertTrue(page.live.isEmpty())
        page.bridge.message("loaded:organs")
        assertEquals(listOf(true), page.live)

        page.bridge.show(scene(TwinLayer.Vessels))
        assertEquals(listOf("skin", "skeleton", "organs", "vessels").map { "files/twin3d/$it.glb" }, page.reads)
    }

    @Test
    fun `the bridge passes on a tapped group, never a name the twin does not know`() {
        val page = Page()
        page.bridge.message("select:HEART_CIRCULATION")
        page.bridge.message("select:REST")
        page.bridge.message("select:alert(1)")
        assertEquals(listOf("HEART_CIRCULATION"), page.selected)
    }

    @Test
    fun `a device that cannot draw keeps the pictures and a file that failed is asked for again`() {
        val page = Page()
        page.bridge.message("unsupported")
        assertEquals(listOf(false), page.live)

        val retry = Page().apply { fail = "files/twin3d/organs.glb" }
        retry.bridge.show(scene())
        retry.bridge.message("ready")
        retry.fail = null
        retry.bridge.show(scene(selected = "LUNGS"))
        assertEquals(listOf("skin", "skeleton", "organs", "organs").map { "files/twin3d/$it.glb" }, retry.reads)
    }

    @Test
    fun `the page holds the stage and the viewer's script`() {
        val page = twinPage("var ShifaTwin3D={};")
        assertTrue(page.contains("""<div id="stage"></div><script>var ShifaTwin3D={};</script>"""))
        assertTrue(page.endsWith("<script>window.twin=ShifaTwin3D.boot()</script></body></html>"))
        assertFalse(File("src/commonMain/composeResources/${TwinScene.VIEWER}").readText().contains("</script"))
    }
}
