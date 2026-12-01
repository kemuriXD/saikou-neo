import org.junit.Assert.assertEquals
import org.junit.Test

class UnitTestForksTest {
    @Test
    fun usesHalfTheCores() {
        assertEquals(2, unitTestForks(4))
        assertEquals(3, unitTestForks(6))
    }

    @Test
    fun keepsAtLeastOneFork() {
        assertEquals(1, unitTestForks(1))
        assertEquals(1, unitTestForks(2))
    }

    @Test
    fun staysAtFourOnBigMachines() {
        assertEquals(4, unitTestForks(8))
        assertEquals(4, unitTestForks(32))
    }
}
