package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Sonic VR", appName)
  }

  @Test
  fun `all virtua sonic glb assets exist and parse`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val expectedModels = listOf(
      "Sonic_Hand_760.glb",
      "Cheese_563.glb",
      "Ring_608.glb",
      "Spinner_618.glb",
      "enm_eggpawn_HD_638.glb",
      "enm_beeton_HD.001_624.glb",
      "loop_pHelix1_639.glb",
      "_degree_ramp_pCylinder1_634.glb",
      "Rail_Path_Visual_643.glb",
      "Rail_Path_Col_622.glb",
      "SM_Prop_Pillar_Arch_Moss_01_620.glb",
      "SM_Prop_Pillar_01_635.glb",
      "SM_Prop_Pillar_Broken_02_609.glb",
      "ToonTree (UnityEngine.Material)_598.glb",
      "SM_Prop_Fence_02_615.glb",
      "Rock3_653.glb"
    )
    for (file in expectedModels) {
      val bytes = context.assets.open("models/$file").use { it.readBytes() }
      assertEquals("Invalid GLB header for $file", true, com.example.game.render.GlbModelLoader.isValidGlbHeader(bytes))
    }
  }
}
