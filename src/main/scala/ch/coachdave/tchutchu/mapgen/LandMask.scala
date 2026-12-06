package ch.coachdave.tchutchu.mapgen

import org.locationtech.jts.geom.{Coordinate, Geometry as JtsGeometry, GeometryFactory, Polygon}

import java.io.{BufferedInputStream, DataInputStream}
import java.util.zip.GZIPInputStream
import scala.util.Try

/**
 * Land polygons from Natural Earth's 1:10m land layer (public domain), packed in `geo/land.bin.gz`.
 *
 * Some regions' official boundaries run out to sea (Scotland's includes its territorial waters), which
 * draws round blobs around every island. Clipping the outline to land brings back the coast.
 */
object LandMask:

  /** Trim only when at least this share of the outline's area is sea; inland regions stay untouched. */
  val MinSeaShare = 0.05
  /** Islands smaller than this share of the clipped area are dropped (they would be specks on the board). */
  val MinIslandShare = 0.002

  private val gf = GeometryFactory()

  private lazy val land: Vector[Polygon] = Try(load()).getOrElse(Vector.empty)

  /** Format: big-endian ints; polygon count, then per polygon its ring count, then per ring the point count and delta-coded lon/lat in 1e-5 degrees. */
  private def load(): Vector[Polygon] =
    val in = getClass.getResourceAsStream("/geo/land.bin.gz")
    if in == null then Vector.empty
    else
      val d = DataInputStream(BufferedInputStream(GZIPInputStream(in), 1 << 16))
      try
        Vector.fill(d.readInt()) {
          val rings = Vector.fill(d.readInt()) {
            var (x, y) = (0, 0)
            val cs = Array.fill(d.readInt()) { x += d.readInt(); y += d.readInt(); Coordinate(x / 1e5, y / 1e5) }
            gf.createLinearRing(if cs.head.equals2D(cs.last) then cs else cs :+ Coordinate(cs.head))
          }
          gf.createPolygon(rings.head, rings.tail.toArray)
        }
      finally d.close()

  private def polygon(ring: List[LatLon]): JtsGeometry =
    val cs = ring.map(p => Coordinate(p.lon, p.lat)).toArray
    val closed = if cs.head.equals2D(cs.last) then cs else cs :+ Coordinate(cs.head)
    gf.createPolygon(closed).buffer(0)

  /** The outline clipped to land, or the outline itself when it has little sea, or no land data is available. */
  def clip(outline: List[List[LatLon]]): List[List[LatLon]] =
    Try {
      val region = gf.buildGeometry(java.util.List.of(outline.filter(_.size >= 3).map(polygon)*)).union()
      val env = region.getEnvelopeInternal
      val nearby = land.filter(_.getEnvelopeInternal.intersects(env))
      if nearby.isEmpty then outline
      else
        val clipped = region.intersection(gf.createMultiPolygon(nearby.toArray).buffer(0))
        if clipped.isEmpty || 1 - clipped.getArea / region.getArea < MinSeaShare then outline
        else
          val parts = (0 until clipped.getNumGeometries).map(clipped.getGeometryN).collect { case p: Polygon => p }
          parts.filter(_.getArea >= clipped.getArea * MinIslandShare).toList
            .map(_.getExteriorRing.getCoordinates.toList.map(c => LatLon(c.y, c.x)))
    }.getOrElse(outline)
