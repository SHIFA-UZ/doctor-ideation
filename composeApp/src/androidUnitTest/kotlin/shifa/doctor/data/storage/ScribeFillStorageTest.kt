package shifa.doctor.data.storage

import com.google.common.truth.Truth.assertThat
import com.russhwolf.settings.MapSettings
import org.junit.Test

class ScribeFillStorageTest {
    @Test
    fun `a note is remembered on this device, across restarts`() {
        val store = MapSettings()
        val classToTest = ScribeFillStorage { store }
        assertThat(classToTest.has(7)).isFalse()
        classToTest.add(7)
        classToTest.add(7)
        assertThat(classToTest.has(7)).isTrue()
        assertThat(ScribeFillStorage { store }.has(7)).isTrue()
        assertThat(ScribeFillStorage { store }.has(8)).isFalse()
    }

    @Test
    fun `only the newest notes are kept`() {
        val store = MapSettings()
        val classToTest = ScribeFillStorage { store }
        (1L..250L).forEach(classToTest::add)
        val restarted = ScribeFillStorage { store }
        assertThat(restarted.has(250)).isTrue()
        assertThat(restarted.has(51)).isTrue()
        assertThat(restarted.has(50)).isFalse()
    }

    @Test
    fun `without a store the notes are remembered for this run`() {
        val classToTest = ScribeFillStorage { error("no store") }
        classToTest.add(7)
        assertThat(classToTest.has(7)).isTrue()
    }
}
