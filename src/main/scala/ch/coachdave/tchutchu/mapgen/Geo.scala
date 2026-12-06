package ch.coachdave.tchutchu.mapgen

/** Raw geographic input for the generator, independent of where it came from (OpenStreetMap, fixtures). */
case class LatLon(lat: Double, lon: Double)

case class GeoPlace(osmId: Long, name: String, pos: LatLon, population: Long, kind: String)

case class GeoPeak(name: String, pos: LatLon, elevation: Double)

case class GeoLake(name: String, rings: List[List[LatLon]])

/**
 * @param name     display name of the region (e.g. "Bretagne, France")
 * @param outline  outer rings of the region boundary (several for islands)
 */
case class RegionData(
  name: String,
  outline: List[List[LatLon]],
  places: List[GeoPlace],
  peaks: List[GeoPeak],
  lakes: List[GeoLake]
)

/** 2D point in map (SVG) coordinates. */
case class Pt(x: Double, y: Double):
  def -(o: Pt): Pt = Pt(x - o.x, y - o.y)
  def +(o: Pt): Pt = Pt(x + o.x, y + o.y)
  def *(k: Double): Pt = Pt(x * k, y * k)
  def dot(o: Pt): Double = x * o.x + y * o.y
  def cross(o: Pt): Double = x * o.y - y * o.x
  def norm: Double = math.sqrt(x * x + y * y)
  def dist(o: Pt): Double = (this - o).norm

object Geometry:

  /** Equirectangular projection centred on the region, scaled to a fixed map width. */
  case class Projection(lat0: Double, lon0: Double, k: Double, offX: Double, offY: Double):
    private val cosLat = math.cos(math.toRadians(lat0))
    def apply(p: LatLon): Pt = Pt((p.lon - lon0) * cosLat * k + offX, (lat0 - p.lat) * k + offY)

  def fitProjection(points: Seq[LatLon], width: Double, padding: Double, maxHeight: Double): (Projection, Double) =
    require(points.nonEmpty, "cannot fit a projection on no points")
    val lat0 = (points.map(_.lat).min + points.map(_.lat).max) / 2
    val lon0 = (points.map(_.lon).min + points.map(_.lon).max) / 2
    val unit = Projection(lat0, lon0, 1, 0, 0)
    val raw = points.map(unit(_))
    val (minX, maxX, minY, maxY) = (raw.map(_.x).min, raw.map(_.x).max, raw.map(_.y).min, raw.map(_.y).max)
    val spanX = math.max(maxX - minX, 1e-9)
    val spanY = math.max(maxY - minY, 1e-9)
    val k = math.min((width - 2 * padding) / spanX, (maxHeight - 2 * padding) / spanY)
    val usedW = spanX * k
    val height = spanY * k + 2 * padding
    val proj = Projection(lat0, lon0, k, -minX * k + padding + (width - 2 * padding - usedW) / 2, -minY * k + padding)
    (proj, height)

  /** Even-odd point in polygon test over several rings. */
  def inside(p: Pt, rings: Seq[Seq[Pt]]): Boolean =
    var in = false
    for ring <- rings if ring.size >= 3 do
      var j = ring.size - 1
      for i <- ring.indices do
        val a = ring(i)
        val b = ring(j)
        if (a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x then in = !in
        j = i
    in

  /** Proper intersection of segments ab and cd (shared endpoints do not count). */
  def segmentsCross(a: Pt, b: Pt, c: Pt, d: Pt): Boolean =
    def orient(p: Pt, q: Pt, r: Pt): Double = (q - p).cross(r - p)
    val eps = 1e-9
    val d1 = orient(c, d, a)
    val d2 = orient(c, d, b)
    val d3 = orient(a, b, c)
    val d4 = orient(a, b, d)
    ((d1 > eps && d2 < -eps) || (d1 < -eps && d2 > eps)) && ((d3 > eps && d4 < -eps) || (d3 < -eps && d4 > eps))

  def distToSegment(p: Pt, a: Pt, b: Pt): Double =
    val ab = b - a
    val len2 = ab.dot(ab)
    if len2 == 0 then p.dist(a)
    else
      val t = math.max(0, math.min(1, (p - a).dot(ab) / len2))
      p.dist(a + ab * t)

  /** Douglas–Peucker simplification of an open or closed polyline. */
  def simplify(points: Vector[Pt], tolerance: Double): Vector[Pt] =
    if points.size <= 3 then points
    else
      val keep = Array.fill(points.size)(false)
      keep(0) = true
      keep(points.size - 1) = true
      val stack = scala.collection.mutable.Stack((0, points.size - 1))
      while stack.nonEmpty do
        val (s, e) = stack.pop()
        var maxD = 0.0
        var idx = -1
        for i <- s + 1 until e do
          val d = distToSegment(points(i), points(s), points(e))
          if d > maxD then
            maxD = d
            idx = i
        if idx >= 0 && maxD > tolerance then
          keep(idx) = true
          stack.push((s, idx))
          stack.push((idx, e))
      points.indices.filter(keep).map(points).toVector

  def polygonArea(ring: Seq[Pt]): Double =
    if ring.size < 3 then 0
    else math.abs(ring.indices.map(i => ring(i).cross(ring((i + 1) % ring.size))).sum) / 2

  /**
   * Joins open ways into closed rings by matching endpoints (OSM multipolygon members).
   * Ways that cannot be closed are returned as they are.
   */
  def stitchRings(ways: List[List[LatLon]]): List[List[LatLon]] =
    val open = scala.collection.mutable.ListBuffer.from(ways.filter(_.size >= 2))
    val result = scala.collection.mutable.ListBuffer.empty[List[LatLon]]
    while open.nonEmpty do
      var ring = open.remove(0)
      var progress = true
      while ring.head != ring.last && progress do
        progress = false
        val idx = open.indexWhere(w => w.head == ring.last || w.last == ring.last)
        if idx >= 0 then
          val w = open.remove(idx)
          ring = ring ++ (if w.head == ring.last then w.tail else w.reverse.tail)
          progress = true
      result += ring
    result.toList
