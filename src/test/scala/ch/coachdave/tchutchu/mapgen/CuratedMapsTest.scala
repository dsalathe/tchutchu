package ch.coachdave.tchutchu.mapgen

import ch.coachdave.tchutchu.game.GameMap
import org.scalatest.funsuite.AnyFunSuite

class CuratedMapsTest extends AnyFunSuite:
  private val service = MapService(_ => throw RegionSourceUnavailableException("offline"))

  test("every curated map listed in index.txt loads and is served without network") {
    val listed = scala.io.Source.fromResource("maps/index.txt").getLines().map(_.trim).count(l => l.nonEmpty && !l.startsWith("#"))
    assert(service.curated.size == listed)
    service.curated.foreach { m =>
      assert(service.generate(GenParams(m.region, m.cities, m.seed)).id == m.id)
      assert(m.stats.connected, m.id)
      assert(GameMap.from(m).routes.size == m.routes.size)
    }
  }
