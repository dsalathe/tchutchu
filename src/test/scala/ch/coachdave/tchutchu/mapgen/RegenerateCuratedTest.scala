package ch.coachdave.tchutchu.mapgen

import org.scalatest.funsuite.AnyFunSuite

/**
 * Rebuilds region data from the curated boards (their stations become the town pool, the projection is
 * inverted from the stations' coordinates) and runs the generator again, offline.
 */
class RegenerateCuratedTest extends AnyFunSuite:
  import RegenerateCuratedTest.rebuild

  private val service = MapService(_ => throw RegionSourceUnavailableException("offline"))

  private def nearest(g: GeneratedMap): Seq[Double] =
    g.stations.map(s => g.stations.filter(_ != s).map(o => math.hypot(s.x - o.x, s.y - o.y)).min)

  test("inland, evenly spread boards keep the network they were curated with") {
    for m <- service.curated if Set("switzerland-36-1", "bretagne-36-1")(m.id) do
      val g = MapGenerator.generate(rebuild(m), GenParams(m.region, m.cities, m.seed))
      assert(g.stations.map(_.name) == m.stations.map(_.name), m.id)
      // colors and tunnels depend on the full peak list, which the curated file trims; second tracks were
      // added to the curated boards by MapGenerator.rebalance, on top of the ones they already had
      def links(x: GeneratedMap) = x.routes.map(r => (r.from, r.to, r.length)).distinct.sorted
      assert(links(g) == links(m), m.id)
  }

  test("every board keeps stations apart and offers enough car slots") {
    for m <- service.curated do
      val g = MapGenerator.generate(rebuild(m), GenParams(m.region, m.cities, m.seed))
      info(f"${m.id}: ${g.stations.size} stations, ${g.routes.size} routes, ${g.stats.totalLength} cars, closest pair ${nearest(g).min}%.0f")
      assert(g.stations.size >= GenParams.MinCities)
      assert(nearest(g).min >= MapGenerator.MinStationSpacing - 0.1, m.id)
      assert(g.stats.totalLength >= 140, m.id)
      assert(g.routes.count(_.length == 1) <= g.routes.size * 0.35, m.id)
  }

object RegenerateCuratedTest:
  def rebuild(m: GeneratedMap): RegionData =
    val st = m.stations
    def fit(xs: Seq[Double], ys: Seq[Double]) =
      val (mx, my) = (xs.sum / xs.size, ys.sum / ys.size)
      val a = xs.zip(ys).map((x, y) => (x - mx) * (y - my)).sum / xs.map(x => (x - mx) * (x - mx)).sum
      (a, my - a * mx)
    val (ax, bx) = fit(st.map(_.lon), st.map(_.x))
    val (ay, by) = fit(st.map(_.lat), st.map(_.y))
    def inv(x: Double, y: Double) = LatLon((y - by) / ay, (x - bx) / ax)
    RegionData(
      m.title,
      m.outline.map(_.points.map(p => inv(p(0), p(1)))),
      st.map(s => GeoPlace(s.id, s.name, LatLon(s.lat, s.lon), s.population, "town")),
      m.peaks.map(p => GeoPeak("", inv(p.x, p.y), p.elevation)),
      Nil)
