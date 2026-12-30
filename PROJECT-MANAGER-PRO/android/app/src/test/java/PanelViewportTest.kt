package com.projectmanagerpro
import org.junit.Test
class PanelViewportTest {
 @Test fun fitsNarrowAndNormalScreens(){
  check(PanelViewport.contentWidth(320,312,22)==298)
  check(PanelViewport.contentWidth(360,312,22)==312)
  check(PanelViewport.contentWidth(240,312,22)==218)
  check(PanelViewport.detailsHeight(800)==456)
  check(PanelViewport.detailsHeight(320)==182)
 }
}
