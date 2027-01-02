package com.xanyme.app
import com.xanyme.app.data.Additions12333
import org.junit.Assert.assertEquals
import org.junit.Test
class Additions12333Test {
 @Test fun capAndRestore() {
  assertEquals(480, Additions12333.effectiveQuality(1080, true))
  assertEquals(360, Additions12333.effectiveQuality(360, true))
  assertEquals(1080, Additions12333.qualityOnDisable(480, 1080))
  assertEquals(720, Additions12333.qualityOnDisable(720, 1080))
 }
}
