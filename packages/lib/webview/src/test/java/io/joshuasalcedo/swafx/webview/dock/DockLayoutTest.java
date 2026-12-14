package io.joshuasalcedo.swafx.webview.dock;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.joshuasalcedo.swafx.webview.client.Geometry;
import io.joshuasalcedo.swafx.webview.client.Monitor;
import io.joshuasalcedo.swafx.webview.client.WindowOptions;
import io.joshuasalcedo.swafx.webview.dock.Docking.Panel;
import io.joshuasalcedo.swafx.webview.dock.Docking.Style;
import io.joshuasalcedo.swafx.webview.dock.Docking.Zone;

/** What the dock package works out by itself: layouts, zones, panels, kept places. */
class DockLayoutTest {

  @Test
  void mdiLayoutsCoverTheArea() {
    assertThat(MdiLayout.COLUMNS.places(2, 0, 0, 800, 600)).containsExactly(new double[] {0, 0, 400, 600}, new double[] {400, 0, 400, 600});
    assertThat(MdiLayout.ROWS.places(3, 0, 30, 900, 600)).extracting(b -> b[1]).containsExactly(30.0, 230.0, 430.0);
    List<double[]> grid = MdiLayout.GRID.places(3, 0, 0, 800, 600);
    assertThat(grid.get(2)).containsExactly(0, 300, 800, 300); // the last row's share the width
    List<double[]> cascade = MdiLayout.CASCADE.places(3, 0, 0, 1000, 800);
    assertThat(cascade.get(1)[0] - cascade.get(0)[0]).isEqualTo(MdiLayout.STEP);
    assertThat(MdiLayout.GRID.places(0, 0, 0, 1, 1)).isEmpty();
  }

  @Test
  void zonesAreWhereThePointerIs() {
    var all = EnumSet.allOf(Zone.class);
    assertThat(Docking.zoneAt(Style.TARGET_AREA, all, 1000, 800, 50, 400, 0.25, 40)).contains(Zone.LEFT);
    assertThat(Docking.zoneAt(Style.TARGET_AREA, all, 1000, 800, 500, 400, 0.25, 40)).contains(Zone.CENTER);
    assertThat(Docking.zoneAt(Style.TARGET_AREA, all, 1000, 800, 500, 790, 0.25, 40)).contains(Zone.BOTTOM);
    assertThat(Docking.zoneAt(Style.TARGET_AREA, EnumSet.of(Zone.CENTER), 1000, 800, 50, 400, 0.25, 40)).contains(Zone.CENTER);
    assertThat(Docking.zoneAt(Style.TARGET_AREA, all, 1000, 800, -1, 400, 0.25, 40)).isEmpty();
    assertThat(Docking.zoneAt(Style.TAB_STRIP, all, 1000, 800, 500, 20, 0.25, 40)).contains(Zone.CENTER);
    assertThat(Docking.zoneAt(Style.TAB_STRIP, all, 1000, 800, 500, 200, 0.25, 40)).isEmpty();
    double[] right = Docking.guide(Zone.RIGHT, 500, 400);
    assertThat(Docking.zoneAt(Style.GUIDES, all, 1000, 800, right[0] + 1, right[1] + 1, 0.25, 40)).contains(Zone.RIGHT);
    assertThat(Docking.zoneAt(Style.GUIDES, all, 1000, 800, 10, 10, 0.25, 40)).isEmpty();
  }

  @Test
  void panelsTakeTheirSidesAndLeaveTheRoom() {
    assertThat(Docking.panel(600, 1000, 0.35, 160)).isEqualTo(350);
    assertThat(Docking.panel(100, 1000, 0.35, 160)).isEqualTo(160);
    List<double[]> where = Docking.arrange(List.of(new Panel("wv-2", Zone.LEFT, 200), new Panel("wv-3", Zone.TOP, 100),
        new Panel("wv-4", Zone.CENTER, 0)), 1000, 800);
    assertThat(where.get(0)).containsExactly(0, 0, 200, 800);
    assertThat(where.get(1)).containsExactly(200, 0, 800, 100);
    assertThat(where.get(2)).containsExactly(200, 100, 800, 700);
    assertThat(where.getLast()).containsExactly(200, 100, 800, 700);
    assertThat(Docking.edgeBounds(Zone.RIGHT, 1000, 800, 300)).containsExactly(700, 0, 300, 800);
    assertThat(Docking.bounds(Zone.BOTTOM, 1000, 800, 40)).containsExactly(0, 420, 1000, 380);
  }

  @Test
  void placesAreKeptInOneFileAndApplied(@TempDir Path dir) throws Exception {
    WindowPlaces places = WindowPlaces.in(dir.resolve("sub").resolve("windows.json"));
    assertThat(places.read("main")).isEmpty();
    places.write("main", new WindowPlaces.Place(10, 20, 800, 600, true));
    places.write("other", new WindowPlaces.Place(1, 2, 3, 4, false));
    assertThat(WindowPlaces.in(dir.resolve("sub").resolve("windows.json")).read("main"))
        .contains(new WindowPlaces.Place(10, 20, 800, 600, true));
    assertThat(places.apply("main", WindowOptions.html("<p>")).toString()).contains("html");
    places.forget("main");
    assertThat(places.read("main")).isEmpty();
    assertThat(places.read("other")).isPresent();
    Files.writeString(dir.resolve("broken.json"), "{not json");
    assertThat(WindowPlaces.in(dir.resolve("broken.json")).read("main")).isEmpty();
  }

  @Test
  void aWindowBarelyOnAMonitorIsMeasured() {
    Monitor main = new Monitor("1", 0, 0, 1920, 1080, 1, true, true);
    assertThat(WindowPlaces.covers(main, new Geometry(100, 100, 800, 600, 1, false, false, false, false, true))).isEqualTo(1);
    assertThat(WindowPlaces.covers(main, new Geometry(3000, 100, 800, 600, 1, false, false, false, false, true))).isZero();
  }
}
