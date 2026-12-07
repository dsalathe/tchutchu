package ch.coachdave.tchutchu.mapgen

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

import java.net.URI
import java.net.URLEncoder
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.concurrent.{Semaphore, TimeUnit}
import scala.jdk.CollectionConverters.*

trait RegionSource:
  /** Loads boundary, towns, peaks and lakes for a free-text region name. */
  def load(region: String): RegionData

class RegionNotFoundException(msg: String) extends RuntimeException(msg)
class RegionSourceUnavailableException(msg: String, cause: Throwable = null) extends RuntimeException(msg, cause)

/**
 * Reads a region from OpenStreetMap: Nominatim resolves the name to a boundary relation (with a simplified
 * polygon, far-off islands dropped), and an Overpass query fetches towns, peaks and lakes with a Wikidata entry
 * inside its bounding box. A region with too few towns gets villages (then suburbs and hamlets); a very large one
 * only cities. Every Overpass server is tried twice; when all fail, places and peaks come from Wikidata instead
 * (tile by tile, no lakes then). Calls are serialized to stay polite with the public instances; callers cache results.
 */
@Component
class OsmRegionSource(
  @Value("${mapgen.nominatim-url:https://nominatim.openstreetmap.org}") nominatimUrl: String,
  /** Comma-separated Overpass endpoints, tried in order (the main instance is sometimes unreachable from cloud hosts). */
  @Value("${mapgen.overpass-urls:https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter,https://overpass.private.coffee/api/interpreter,https://maps.mail.ru/osm/tools/overpass/api/interpreter}") overpassUrls: String,
  @Value("${mapgen.wikidata-url:https://query.wikidata.org/sparql}") wikidataUrl: String,
  @Value("${mapgen.user-agent:TchuTchu-MapGenerator/1.0 (+https://tchutchu.dsalathe.dev)}") userAgent: String
) extends RegionSource:

  private val log = LoggerFactory.getLogger(classOf[OsmRegionSource])
  private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
  private val json = JsonMapper.builder().build()
  private val permit = new Semaphore(1, true)
  import OsmRegionSource.{Bbox, Scale}

  override def load(region: String): RegionData =
    if !permit.tryAcquire(60, TimeUnit.SECONDS) then throw RegionSourceUnavailableException("Map generator is busy, try again in a minute")
    try
      val (name, bbox, outline) = resolve(region)
      val scale = OsmRegionSource.scaleOf(bbox)
      val (places, peaks, lakes) = features(name, bbox, outline, scale)
      RegionData(name, outline, places, peaks, lakes)
    finally permit.release()

  private def get(url: String, timeoutSeconds: Int): JsonNode =
    val req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSeconds))
      .header("User-Agent", userAgent).header("Accept", "application/json").GET().build()
    send(req)

  private def send(req: HttpRequest): JsonNode =
    try
      val res = http.send(req, HttpResponse.BodyHandlers.ofString(UTF_8))
      if res.statusCode() != 200 then
        log.warn("OSM request {} failed with {}", req.uri().getHost, res.statusCode())
        throw RegionSourceUnavailableException(s"${req.uri().getHost} answered ${res.statusCode()}: ${OsmRegionSource.snippet(res.body())}")
      try json.readTree(res.body())
      catch case e: tools.jackson.core.JacksonException =>
        log.warn("Unreadable answer from {}: {}", req.uri().getHost, OsmRegionSource.snippet(res.body(), 600))
        throw RegionSourceUnavailableException(s"${req.uri().getHost} returned an unreadable answer: ${OsmRegionSource.snippet(res.body().replaceAll("(?s).*?Error</strong>:", "Error:"), 300)}", e)
    catch
      case e: RegionSourceUnavailableException => throw e
      case e: java.io.IOException =>
        log.warn("OSM request to {} failed", req.uri().getHost, e)
        throw RegionSourceUnavailableException(s"OpenStreetMap service unreachable (${req.uri().getHost}: ${e.getClass.getSimpleName}), try again later", e)
      case e: InterruptedException =>
        Thread.currentThread().interrupt()
        throw RegionSourceUnavailableException("Interrupted", e)

  /** Runs `call` and tries it once more after a pause when it fails. */
  private def withRetry[A](what: String, pauseMs: Long = 3000)(call: => A): A =
    try call
    catch case e: RegionSourceUnavailableException =>
      log.info("{} failed ({}), retrying once", what, e.getMessage)
      Thread.sleep(pauseMs)
      call

  /** Returns the region name, its bounding box (south, west, north, east) and its outline. Far-off small
   * islands (Tokyo's Ogasawara islands, for instance) are dropped so they do not blow up the box. */
  private def resolve(region: String): (String, Bbox, List[List[LatLon]]) =
    val q = URLEncoder.encode(region, UTF_8)
    val url = s"$nominatimUrl/search?q=$q&format=jsonv2&limit=8&polygon_geojson=1&polygon_threshold=0.003&accept-language=en"
    val results = withRetry("Nominatim")(get(url, 20)).values().asScala.toList
    val hit = results.find { r =>
      r.path("osm_type").asString("") == "relation" &&
        Set("Polygon", "MultiPolygon").contains(r.path("geojson").path("type").asString(""))
    }.getOrElse(throw RegionNotFoundException(s"No region boundary found for \"$region\""))
    val geo = hit.path("geojson")
    val polygons: List[JsonNode] =
      if geo.path("type").asString("") == "Polygon" then List(geo.path("coordinates"))
      else geo.path("coordinates").values().asScala.toList
    val rings = polygons.flatMap(_.values().asScala.headOption) // outer ring of each polygon
      .map(ring => ring.values().asScala.toList.map(c => LatLon(c.get(1).asDouble(), c.get(0).asDouble())))
    val outline = OsmRegionSource.dropOutlyingIslands(rings)
    if outline.isEmpty then throw RegionNotFoundException(s"No region boundary found for \"$region\"")
    val bbox = OsmRegionSource.bboxOf(outline)
    val name = hit.path("display_name").asString(region).split(",").map(_.trim).distinct.take(2).mkString(", ")
    if OsmRegionSource.scaleOf(bbox) == Scale.TooLarge then
      throw RegionNotFoundException(s"$name is too large for one board; try a country or a state instead")
    (name, bbox, outline)

  /** Towns, peaks and lakes. Villages (then hamlets and suburbs) are added when a small region has
   * too few towns; very large regions only ask for cities. Overpass first, Wikidata when every Overpass server fails. */
  private def features(name: String, bbox: Bbox, outline: List[List[LatLon]], scale: Scale): (List[GeoPlace], List[GeoPeak], List[GeoLake]) =
    val overpass =
      try
        val (places, peaks, lakes) = OsmRegionSource.parseElements(overpassElements(OsmRegionSource.overpassQuery(bbox, scale)))
        Right((fill(places, outline, OsmRegionSource.fillTiers(bbox, scale)) { tier =>
          OsmRegionSource.parseElements(overpassElements(OsmRegionSource.overpassPlacesQuery(bbox, tier)))._1
        }, peaks, lakes))
      catch case e: RegionSourceUnavailableException => Left(e)
    overpass match
      case Right(found) => found
      case Left(e) =>
        log.warn("Overpass failed, falling back to Wikidata: {}", e.getMessage)
        try
          val (places, peaks) = wikidataFeatures(bbox, scale, OsmRegionSource.wikidataMinPopulation(scale))
          val filled = fill(places, outline, OsmRegionSource.wikidataFillPopulations(bbox, scale)) { minPop =>
            wikidataPlaces(bbox, minPop)
          }
          (filled, peaks, Nil)
        catch case w: RegionSourceUnavailableException =>
          log.warn("Wikidata failed too: {}", w.getMessage)
          throw RegionSourceUnavailableException(
            s"The map data services (OpenStreetMap and Wikidata) are not answering for $name right now. " +
              "Try again in a few minutes, or pick a smaller region.", w)

  /** Adds smaller places, tier by tier, until the region holds [[OsmRegionSource.FillTarget]] places. */
  private def fill[T](places: List[GeoPlace], outline: List[List[LatLon]], tiers: List[T])(more: T => List[GeoPlace]): List[GeoPlace] =
    tiers.foldLeft(places) { (acc, tier) =>
      val inside = OsmRegionSource.countInside(acc, outline)
      if inside >= OsmRegionSource.FillTarget then acc
      else
        log.info("Only {} places inside the region, adding {}", inside, tier)
        try
          val seen = acc.map(_.osmId).toSet
          acc ++ more(tier).filterNot(p => seen(p.osmId))
        catch case e: RegionSourceUnavailableException =>
          log.warn("Could not add {}: {}", tier, e.getMessage)
          acc
    }

  private def overpassElements(query: String): List[JsonNode] =
    val body = "data=" + URLEncoder.encode(query, UTF_8)
    val endpoints = overpassUrls.split(",").map(_.trim).filter(_.nonEmpty).toList
    if endpoints.isEmpty then throw RegionSourceUnavailableException("No Overpass endpoint configured")
    def once(url: String, timeoutSeconds: Long): JsonNode =
      val req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(timeoutSeconds))
        .header("User-Agent", userAgent)
        .header("Accept", "application/json")
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body)).build()
      val answer = send(req)
      val remark = answer.path("remark").asString("")
      if answer.path("elements").isEmpty && remark.nonEmpty then
        throw RegionSourceUnavailableException(s"${req.uri().getHost} gave no data: ${OsmRegionSource.snippet(remark, 300)}")
      answer
    // Two rounds over every server (busy servers often answer a few seconds later), within an overall deadline.
    val deadline = System.nanoTime() + OsmRegionSource.OverpassBudgetSeconds * 1_000_000_000L
    val attempts = endpoints ++ endpoints
    val failures = List.newBuilder[String]
    attempts.iterator.zipWithIndex.map { (url, i) =>
      if i == endpoints.size then Thread.sleep(4000)
      val left = (deadline - System.nanoTime()) / 1_000_000_000L
      if left < 15 then None
      else
        try Some(once(url, math.min(120L, left)))
        catch case e: RegionSourceUnavailableException =>
          log.warn("Overpass endpoint {} failed ({})", url, e.getMessage)
          failures += e.getMessage
          None
    }.collectFirst { case Some(a) => a.path("elements").values().asScala.toList }
      .getOrElse(throw RegionSourceUnavailableException(s"All Overpass servers failed: ${failures.result().mkString(" | ")}"))

  private def wikidataRun(query: String): List[JsonNode] =
    val url = s"$wikidataUrl?format=json&query=${URLEncoder.encode(query, UTF_8)}"
    get(url, 75).path("results").path("bindings").values().asScala.toList

  /** Places from Wikidata, queried tile by tile on large regions (one big box times out). */
  private def wikidataPlaces(bbox: Bbox, minPop: Long): List[GeoPlace] =
    val rows = OsmRegionSource.tiles(bbox).flatMap { case (s, w, n, e) =>
      withRetry("Wikidata places")(wikidataRun(OsmRegionSource.wikidataPlacesQuery(s, w, n, e, minPop)))
    }
    OsmRegionSource.parseWikidataPlaces(rows)

  private def wikidataFeatures(bbox: Bbox, scale: Scale, minPop: Long): (List[GeoPlace], List[GeoPeak]) =
    val places = wikidataPlaces(bbox, minPop)
    val peaks =
      try OsmRegionSource.parseWikidataPeaks(OsmRegionSource.tiles(bbox).flatMap { case (s, w, n, e) =>
        wikidataRun(OsmRegionSource.wikidataPeaksQuery(s, w, n, e, OsmRegionSource.minPeak(scale)))
      })
      catch case ex: RegionSourceUnavailableException =>
        log.warn("Wikidata peaks failed, map will have fewer tunnels: {}", ex.getMessage)
        Nil
    (places, peaks)

object OsmRegionSource:

  /** (south, west, north, east) in degrees. */
  type Bbox = (Double, Double, Double, Double)

  /** Normal regions get towns, villages if needed, peaks from 1500 m and lakes; large ones only cities and high peaks. */
  enum Scale:
    case Normal, Large, TooLarge

  /** Places wanted inside the outline before smaller ones stop being added (twice the default board size). */
  val FillTarget = 72
  /** Seconds spent on Overpass (all servers, both rounds) before falling back to Wikidata. */
  val OverpassBudgetSeconds = 170L

  /** Approximate area in square degrees of latitude (longitude shrunk by the cosine of the latitude). */
  def area(b: Bbox): Double =
    val (s, w, n, e) = b
    (n - s) * (e - w) * math.cos(math.toRadians((s + n) / 2))

  def scaleOf(b: Bbox): Scale =
    val (s, w, n, e) = b
    if area(b) > 1500 || n - s > 45 || e - w > 70 then Scale.TooLarge
    else if area(b) > 150 then Scale.Large
    else Scale.Normal

  def bboxOf(rings: List[List[LatLon]]): Bbox =
    val pts = rings.flatten
    (pts.map(_.lat).min, pts.map(_.lon).min, pts.map(_.lat).max, pts.map(_.lon).max)

  private def ringArea(ring: List[LatLon]): Double =
    if ring.size < 3 then 0.0
    else
      val k = math.cos(math.toRadians(ring.map(_.lat).sum / ring.size))
      math.abs(ring.zip(ring.tail :+ ring.head).map((a, b) => a.lon * k * b.lat - b.lon * k * a.lat).sum) / 2

  /** Keeps the main polygon, polygons at least half its size, and polygons whose centre lies near it
   * (within half its span, at least `minMargin` degrees). Drops far-off islands such as Tokyo's Ogasawara or Hawaii. */
  def dropOutlyingIslands(rings: List[List[LatLon]], minMargin: Double = 1.0): List[List[LatLon]] =
    val real = rings.filter(_.size >= 3)
    if real.size <= 1 then real
    else
      val main = real.maxBy(ringArea)
      val mainArea = ringArea(main)
      val (s, w, n, e) = bboxOf(List(main))
      val dLat = math.max(minMargin, (n - s) / 2)
      val dLon = math.max(minMargin, (e - w) / 2)
      real.filter { r =>
        val lat = r.map(_.lat).sum / r.size
        val lon = r.map(_.lon).sum / r.size
        ringArea(r) >= mainArea / 2 || (lat >= s - dLat && lat <= n + dLat && lon >= w - dLon && lon <= e + dLon)
      }

  def countInside(places: List[GeoPlace], outline: List[List[LatLon]]): Int =
    val rings = outline.map(_.map(p => Pt(p.lon, p.lat)))
    places.filter(_.name.trim.nonEmpty).filter(p => Geometry.inside(Pt(p.pos.lon, p.pos.lat), rings)).map(_.name).distinct.size

  /** Smaller kinds of places to add, in order, when a region has too few (only on boxes where the answer stays small). */
  def fillTiers(b: Bbox, scale: Scale): List[String] = scale match
    case Scale.Large => List("town")
    case _ =>
      (if area(b) <= 40 then List("village") else Nil) ++
        (if area(b) <= 3 then List("suburb|quarter|neighbourhood|hamlet") else Nil)

  def wikidataMinPopulation(scale: Scale): Long = if scale == Scale.Large then 100000L else 3000L

  def wikidataFillPopulations(b: Bbox, scale: Scale): List[Long] = scale match
    case Scale.Large => List(20000L)
    case _ => (if area(b) <= 40 then List(500L) else Nil) ++ (if area(b) <= 3 then List(1L) else Nil)

  def minPeak(scale: Scale): Int = if scale == Scale.Large then 3000 else 1500

  /** Splits a box into tiles small enough for one Wikidata query each. */
  def tiles(b: Bbox): List[Bbox] =
    val (s, w, n, e) = b
    val size = if area(b) > 150 then 10.0 else 4.0
    val rows = math.max(1, math.ceil((n - s) / size).toInt)
    val cols = math.max(1, math.ceil((e - w) / size).toInt)
    val dy = (n - s) / rows
    val dx = (e - w) / cols
    (for r <- 0 until rows; c <- 0 until cols
      yield (s + r * dy, w + c * dx, s + (r + 1) * dy, w + (c + 1) * dx)).toList

  def overpassQuery(b: Bbox, scale: Scale): String =
    val (s, w, n, e) = b
    val places = if scale == Scale.Large then "city" else "city|town"
    val peaks = if scale == Scale.Large then "^([3-9][0-9]{3})" else "^(1[5-9][0-9]{2}|[2-9][0-9]{3})"
    val lakes =
      if scale == Scale.Large then ""
      else
        """(way["natural"="water"]["water"="lake"]["wikidata"];
          | relation["natural"="water"]["water"="lake"]["wikidata"];);
          |out geom qt;
          |""".stripMargin
    s"""[out:json][timeout:110][bbox:$s,$w,$n,$e];
       |node["place"~"^($places)$$"]["name"];
       |out body qt;
       |node["natural"="peak"]["ele"~"$peaks"];
       |out body qt;
       |""".stripMargin + lakes

  def overpassPlacesQuery(b: Bbox, kinds: String): String =
    val (s, w, n, e) = b
    s"""[out:json][timeout:110][bbox:$s,$w,$n,$e];
       |node["place"~"^($kinds)$$"]["name"];
       |out body qt;
       |""".stripMargin

  private def box(s: Double, w: Double, n: Double, e: Double) =
    s"""SERVICE wikibase:box { ?item wdt:P625 ?loc .
       |  bd:serviceParam wikibase:cornerSouthWest "Point($w $s)"^^geo:wktLiteral .
       |  bd:serviceParam wikibase:cornerNorthEast "Point($e $n)"^^geo:wktLiteral . }""".stripMargin

  private val labels = """SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul,de,fr,it,es". }"""

  /** Metropolitan areas, agglomerations, urban areas, cantons and other regions, which are not towns. */
  private val ExcludedAreaClasses =
    List("Q1907114", "Q159313", "Q702492", "Q23058", "Q10864048", "Q13220204", "Q1620908", "Q82794", "Q2983893")
      .map("wd:" + _).mkString(" ")

  /** Settlements (or municipalities) with at least `minPop` inhabitants inside the box. */
  def wikidataPlacesQuery(s: Double, w: Double, n: Double, e: Double, minPop: Long = 3000): String =
    s"""SELECT ?item ?itemLabel ?loc ?pop WHERE {
       |hint:Query hint:optimizer "None" .
       |${box(s, w, n, e)}
       |?item wdt:P1082 ?pop . FILTER(?pop >= $minPop)
       |{ ?item wdt:P31/wdt:P279* wd:Q486972 } UNION { ?item wdt:P31/wdt:P279* wd:Q15284 }
       |FILTER NOT EXISTS { ?item wdt:P31 ?area . VALUES ?area { $ExcludedAreaClasses } }
       |$labels
       |}""".stripMargin

  /** Mountains, summits and hills of at least `minEle` metres inside the box. */
  def wikidataPeaksQuery(s: Double, w: Double, n: Double, e: Double, minEle: Int = 1500): String =
    s"""SELECT ?item ?itemLabel ?loc ?ele WHERE {
       |hint:Query hint:optimizer "None" .
       |${box(s, w, n, e)}
       |?item wdt:P2044 ?ele . FILTER(?ele >= $minEle)
       |VALUES ?cls { wd:Q8502 wd:Q207326 wd:Q54050 }
       |?item wdt:P31 ?cls .
       |$labels
       |}""".stripMargin

  private def wkt(point: String): Option[LatLon] =
    "Point\\(([-0-9.eE]+) ([-0-9.eE]+)\\)".r.findFirstMatchIn(point).map(m => LatLon(m.group(2).toDouble, m.group(1).toDouble))

  private def qid(b: JsonNode): Long =
    b.path("item").path("value").asString("").reverse.takeWhile(_.isDigit).reverse.toLongOption.getOrElse(0L)

  private def label(b: JsonNode): String =
    val l = b.path("itemLabel").path("value").asString("")
    if l.matches("Q[0-9]+") then "" else l

  def parseWikidataPlaces(bindings: List[JsonNode]): List[GeoPlace] =
    bindings.flatMap { b =>
      for
        pos <- wkt(b.path("loc").path("value").asString(""))
        pop <- b.path("pop").path("value").asString("").toDoubleOption.map(_.toLong)
        name = label(b) if name.nonEmpty
      yield GeoPlace(qid(b), name, pos, pop, if pop >= 100000 then "city" else if pop >= 3000 then "town" else "village")
    }.groupBy(_.osmId).values.map(_.maxBy(_.population)).toList.sortBy(_.osmId)

  def parseWikidataPeaks(bindings: List[JsonNode]): List[GeoPeak] =
    bindings.flatMap { b =>
      for
        pos <- wkt(b.path("loc").path("value").asString(""))
        ele <- b.path("ele").path("value").asString("").toDoubleOption
      yield (qid(b), GeoPeak(label(b), pos, ele))
    }.groupBy(_._1).values.map(_.head._2).toList.sortBy(p => (-p.elevation, p.name))

  /** A short single-line excerpt of a response body, for error messages. */
  def snippet(body: String, max: Int = 160): String =
    val flat = Option(body).getOrElse("").replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim
    if flat.isEmpty then "(empty body)" else if flat.length <= max then flat else flat.take(max) + "…"

  private def parsePopulation(tags: JsonNode, kind: String): Long =
    val raw = tags.path("population").asString("").replaceAll("[\\s,.'’]", "")
    raw.toLongOption.filter(_ > 0).getOrElse(DefaultPopulation.getOrElse(kind, 500L))

  /** Population assumed for a place without a population tag, by its place kind. */
  private val DefaultPopulation =
    Map("city" -> 100000L, "town" -> 10000L, "suburb" -> 5000L, "quarter" -> 3000L, "village" -> 1000L, "neighbourhood" -> 1000L, "hamlet" -> 100L)

  def parseElements(elements: List[JsonNode]): (List[GeoPlace], List[GeoPeak], List[GeoLake]) =
    val places = List.newBuilder[GeoPlace]
    val peaks = List.newBuilder[GeoPeak]
    val lakes = List.newBuilder[GeoLake]
    for el <- elements do
      val tags = el.path("tags")
      val tpe = el.path("type").asString("")
      if tpe == "node" && tags.has("place") then
        val kind = tags.path("place").asString("")
        val name = Option(tags.path("name:en").asString(null)).getOrElse(tags.path("name").asString(""))
        places += GeoPlace(el.path("id").asLong(), name, LatLon(el.path("lat").asDouble(), el.path("lon").asDouble()), parsePopulation(tags, kind), kind)
      else if tpe == "node" && tags.path("natural").asString("") == "peak" then
        tags.path("ele").asString("").takeWhile(c => c.isDigit || c == '.').toDoubleOption.foreach { ele =>
          peaks += GeoPeak(tags.path("name").asString(""), LatLon(el.path("lat").asDouble(), el.path("lon").asDouble()), ele)
        }
      else if tpe == "way" then
        val ring = el.path("geometry").values().asScala.toList.map(g => LatLon(g.path("lat").asDouble(), g.path("lon").asDouble()))
        if ring.size >= 4 then lakes += GeoLake(tags.path("name").asString(""), List(ring))
      else if tpe == "relation" then
        val outers = el.path("members").values().asScala.toList
          .filter(m => m.path("role").asString("") == "outer")
          .map(m => m.path("geometry").values().asScala.toList.map(g => LatLon(g.path("lat").asDouble(), g.path("lon").asDouble())))
        val rings = Geometry.stitchRings(outers).filter(r => r.size >= 4 && r.head == r.last)
        if rings.nonEmpty then lakes += GeoLake(tags.path("name").asString(""), rings)
    (places.result(), peaks.result(), lakes.result())
