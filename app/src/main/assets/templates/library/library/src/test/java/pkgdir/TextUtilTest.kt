package __PKG__

import org.junit.Assert.assertEquals
import org.junit.Test

class TextUtilTest {
    @Test
    fun slug() = assertEquals("halo-dunia", TextUtil.slug("Halo, Dunia!"))
}
