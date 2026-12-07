package ch.coachdave.tchutchu.mapgen

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class MapGeneratorTest extends AnyFlatSpec with Matchers:

  private def stationPt(m: GeneratedMap, i: Int) = Pt(m.stations(i).x, m.stations(i).y)

  private def checkInvariants(m: GeneratedMap, cities: Int): Unit =
    m.stations should have size cities
    m.stations.map(_.name).distinct should have size cities
    m.stats.connected shouldBe true
    m.routes.map(_.id).distinct should have size m.routes.size
    all(m.routes.map(_.length)) should (be >= 1 and be <= 6)
    val allowed = (GeneratedMap.Neutral :: GeneratedMap.CarColors).toSet
    m.routes.map(_.color).filterNot(allowed) shouldBe empty
    // board size: enough car slots for two players with 40 cars each, longest trip well under 40 cars
    m.stats.totalLength should (be >= 110 and be <= 260)
    all(m.tickets.map(_.points)) should be <= MapGenerator.MaxTicketPoints
    // planar: no two routes between different station pairs cross
    val edges = m.routes.map(r => (r.from, r.to)).distinct
    for (a, b) <- edges; (c, d) <- edges if (a, b) != (c, d) do
      withClue(s"${m.stations(a).name}-${m.stations(b).name} crosses ${m.stations(c).name}-${m.stations(d).name}: ") {
        Geometry.segmentsCross(stationPt(m, a), stationPt(m, b), stationPt(m, c), stationPt(m, d)) shouldBe false
      }
    // both tracks of a double route have different colors unless both are neutral
    for (_, tracks) <- m.routes.groupBy(r => (r.from, r.to)) if tracks.size == 2 do
      val colors = tracks.map(_.color)
      (colors.distinct.size == 2 || colors.forall(_ == GeneratedMap.Neutral)) shouldBe true
    // color balance: every car color gets a fair share of the board
    m.stats.colorBalance should be >= 0.6
    // locomotives need tunnels to be useful
    m.stats.tunnels.toDouble / m.routes.size should be >= 0.12
    // tickets are worth the shortest path and are unique
    val d = MapGenerator.shortestPaths(m.stations.size, m.routes)
    for t <- m.tickets do t.points shouldBe d(t.from)(t.to)
    m.tickets.map(t => Set(t.from, t.to)).distinct should have size m.tickets.size
    m.tickets.size should be >= 30
    all(m.tickets.map(_.points)) should be >= 3
    // every city is on at least one ticket
    m.tickets.flatMap(t => List(t.from, t.to)).toSet should have size cities

  "MapGenerator" should "build a balanced map of Switzerland" in {
    val m = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 36, 42))
    checkInvariants(m, 36)
    m.stations.map(_.name) should contain allOf ("Zürich", "Genève", "Basel", "Bern", "Lugano")
    // high Alps produce real tunnels
    m.stats.tunnels should be >= 8
    m.lakes.map(_.name) should contain ("Lac Léman")
    m.attribution should include ("OpenStreetMap")
  }

  it should "be deterministic for the same parameters" in {
    val p = GenParams("Switzerland", 30, 7)
    MapGenerator.generate(Fixtures.switzerland, p) shouldBe MapGenerator.generate(Fixtures.switzerland, p)
  }

  it should "change colors and tickets with the seed" in {
    val a = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 30, 1))
    val b = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 30, 2))
    (a.routes.map(_.color) != b.routes.map(_.color) || a.tickets != b.tickets) shouldBe true
  }

  it should "keep its invariants across many flat regions, seeds and sizes" in {
    for seed <- 1L to 12L; cities <- List(GenParams.MinCities, 34, 44, GenParams.MaxCities) do
      withClue(s"seed=$seed cities=$cities: ") {
        checkInvariants(MapGenerator.generate(Fixtures.synthetic(seed), GenParams("synthetic", cities, seed)), cities)
      }
  }

  it should "refuse regions with too few towns" in {
    val tiny = Fixtures.synthetic(3, towns = 8)
    a[MapGenerator.GenerationException] should be thrownBy MapGenerator.generate(tiny, GenParams("tiny", 24, 1))
  }

  it should "validate parameters" in {
    an[IllegalArgumentException] should be thrownBy GenParams("", 30, 1)
    an[IllegalArgumentException] should be thrownBy GenParams("x", 5, 1)
    an[IllegalArgumentException] should be thrownBy GenParams("x", 500, 1)
  }

  "Balance rules" should "find bridges and long detours as chokepoints, worst first" in {
    import MapGenerator.Edge
    // a square 0-1-2-3 of short routes, a short hop 3-4 whose only other way is the long 4-0, and a dead end 2-6
    val edges = List((0, 1, 1), (1, 2, 1), (2, 3, 1), (3, 0, 1), (3, 4, 1), (4, 0, 8), (2, 6, 2)).map((a, b, len) => (Edge(a, b, 0), len))
    val choke = MapGenerator.chokepoints(7, edges)
    choke shouldBe List((2, 6), (3, 4)) // the only way to station 6, then the hop that costs 8 more cars to go around
  }

  it should "let long routes take any color and give chokepoints a second track" in {
    val m = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 36, 42))
    all(m.routes.filter(_.length >= MapGenerator.AnyColorFromLength).map(_.color)) shouldBe GeneratedMap.Neutral
    val edges = m.routes.groupBy(r => (r.from, r.to)).values.map(_.head).toList.map(r => (MapGenerator.Edge(r.from, r.to, 0), r.length))
    val single = m.routes.filter(_.lane == 0).map(r => (r.from, r.to)).toSet
    val stillSingle = MapGenerator.chokepoints(m.stations.size, edges).filter(single)
    val budget = math.round(edges.size * MapGenerator.MaxChokepointShare).toInt
    (stillSingle.isEmpty || m.routes.count(_.lane == 2) >= budget) shouldBe true
  }

  it should "rebalance an existing board without touching stations, lengths or tickets" in {
    val service = MapService(_ => throw RegionSourceUnavailableException("offline"))
    for m <- service.curated do
      val r = MapGenerator.rebalance(m)
      r.stations shouldBe m.stations
      r.tickets shouldBe m.tickets
      r.routes.map(_.id) shouldBe r.routes.map(_.id).sorted
      r.routes.map(_.id).distinct should have size r.routes.size
      r.routes.groupBy(x => (x.from, x.to)).view.mapValues(_.head.length).toMap shouldBe m.routes.groupBy(x => (x.from, x.to)).view.mapValues(_.head.length).toMap
      MapGenerator.rebalance(r).routes shouldBe r.routes // curated boards are already balanced: running it again changes nothing
  }

  "Town names" should "lose the administrative prefix some sources add" in {
    MapGenerator.tidyName("Metropolitan City of Palermo") shouldBe "Palermo"
    MapGenerator.tidyName("metropolitan city of Sassari") shouldBe "Sassari"
    MapGenerator.tidyName("Cefalù") shouldBe "Cefalù"
    val service = MapService(_ => throw RegionSourceUnavailableException("offline"))
    all(service.curated.flatMap(_.stations.map(_.name))) should not include "ity of"
  }

  "Delaunay" should "triangulate a square into 5 edges" in {
    Delaunay.edges(Vector(Pt(0, 0), Pt(1, 0), Pt(1, 1.1), Pt(0, 1))) should have size 5
  }

  "Geometry.stitchRings" should "join split ways into one ring" in {
    val a = LatLon(0, 0); val b = LatLon(0, 1); val c = LatLon(1, 1)
    Geometry.stitchRings(List(List(a, b), List(c, b), List(c, a))) shouldBe List(List(a, b, c, a))
  }

/** Writes a sample map to target/ for manual inspection of the generator and the frontend renderer. */
class SampleMapDump extends AnyFlatSpec with Matchers:
  "A sample map" should "be written to target/sample-map.json" in {
    val m = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 36, 42))
    val mapper = tools.jackson.databind.json.JsonMapper.builder().addModule(tools.jackson.module.scala.DefaultScalaModule).build()
    val out = java.nio.file.Paths.get("target", "sample-map.json")
    java.nio.file.Files.createDirectories(out.getParent)
    java.nio.file.Files.writeString(out, mapper.writeValueAsString(m))
    java.nio.file.Files.exists(out) shouldBe true
  }
