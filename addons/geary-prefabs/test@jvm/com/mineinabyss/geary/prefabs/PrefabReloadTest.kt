package com.mineinabyss.geary.prefabs

import com.mineinabyss.geary.datatypes.Entity
import com.mineinabyss.geary.helpers.entity
import com.mineinabyss.geary.modules.TestEngineModule
import com.mineinabyss.geary.modules.geary
import com.mineinabyss.geary.modules.observe
import com.mineinabyss.geary.observers.entity.observe
import com.mineinabyss.geary.observers.events.OnSet
import com.mineinabyss.geary.prefabs.configuration.components.InheritPrefabs
import com.mineinabyss.geary.serialization.formats.YamlFormat
import com.mineinabyss.geary.serialization.serialization
import com.mineinabyss.geary.systems.query.query
import com.mineinabyss.geary.test.GearyTest
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import kotlinx.io.files.Path
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import kotlin.io.path.pathString
import kotlin.io.path.writeText

class PrefabReloadTest : GearyTest() {
    @Serializable
    @SerialName("test:observe_click")
    class ObserveClick(val name: String)

    class Clicked

    @TempDir
    lateinit var dir: java.nio.file.Path

    private val clicks = mutableListOf<String>()
    private val loader get() = world.getAddon(Prefabs).loader

    override fun setupGeary() = geary(TestEngineModule) {
        serialization {
            format("yml", ::YamlFormat)
            registerComponentSerializers(
                ObserveClick::class to ObserveClick.serializer(),
                InheritPrefabs::class to InheritPrefabs.Serializer(),
            )
        }
        install(Prefabs)
    }

    @BeforeEach
    fun createPrefabs() {
        world.observe<OnSet>().involving(world.query<ObserveClick>()).exec { (observe) ->
            val name = observe.name
            entity.observe<Clicked>().exec { clicks += name }
            entity.remove<ObserveClick>()
        }
        writePrefab("parent", inherit = null)
        writePrefab("child", inherit = "parent")
    }

    private fun writePrefab(name: String, inherit: String?) = dir.resolve("$name.yml").writeText(
        listOfNotNull("test:observe_click: { name: $name }", inherit?.let { "geary:inherit: [ 'test:$it' ]" }).joinToString("\n")
    )

    private fun loadAll() = loader.load(PrefabPath("test", paths = {
        sequenceOf("parent", "child").map { Path(dir.resolve("$it.yml").pathString) }
    }))

    private fun prefab(name: String) = world.getAddon(Prefabs)[PrefabKey.of("test", name)]!!

    private fun Entity.shouldFire(vararg names: String) {
        clicks.clear()
        emit<Clicked>()
        clicks.shouldContainExactlyInAnyOrder(*names)
    }

    private fun reloadAndCheckInstances(reload: () -> Unit) {
        loadAll()
        val parent = entity { extend(prefab("parent")) }
        val child = entity { extend(prefab("child")) }
        repeat(2) {
            reload()
            parent.shouldFire("parent")
            child.shouldFire("parent", "child")
        }
    }

    @Test
    fun `reloading a child prefab keeps the observers of its parent`() = reloadAndCheckInstances { loader.reload(prefab("child")) }

    @Test
    fun `reloading every prefab keeps one copy of each observer`() = reloadAndCheckInstances { loadAll() }
}
