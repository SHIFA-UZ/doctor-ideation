package shifa.doctor.data

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecentReadsTest {
    private val classToTest = RecentReads<Int, String>(max = 2)

    @Test
    fun `a read that succeeds is remembered and a failed one keeps the last`() =
        runTest {
            assertThat(classToTest[1]).isNull()

            assertThat(classToTest.reading(1) { Result.success("a") }.getOrNull()).isEqualTo("a")
            assertThat(classToTest[1]).isEqualTo("a")

            assertThat(classToTest.reading(1) { Result.failure(Exception()) }.isFailure).isTrue()
            assertThat(classToTest[1]).isEqualTo("a")
        }

    @Test
    fun `only the newest are kept`() =
        runTest {
            classToTest.reading(1) { Result.success("a") }
            classToTest.reading(2) { Result.success("b") }
            // Read again, 1 is the newest; 2 is the one to go.
            classToTest.reading(1) { Result.success("a2") }
            classToTest.reading(3) { Result.success("c") }

            assertThat(classToTest[1]).isEqualTo("a2")
            assertThat(classToTest[2]).isNull()
            assertThat(classToTest[3]).isEqualTo("c")
        }

    @Test
    fun `the end of a session takes everything, a read still under way included`() =
        runTest(UnconfinedTestDispatcher()) {
            classToTest.reading(1) { Result.success("a") }
            val late = CompletableDeferred<Result<String>>()
            launch { classToTest.reading(2) { late.await() } }

            classToTest.clear()
            late.complete(Result.success("b"))

            assertThat(classToTest[1]).isNull()
            assertThat(classToTest[2]).isNull()
        }
}
