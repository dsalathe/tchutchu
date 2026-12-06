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
 * Reads a region from OpenStreetMap: Nominatim resolves the name to a boundary
 * relation (with a simplified polygon), and one Overpass query fetches towns,
 * peaks above 1500 m and lakes with a Wikidata entry (keeps the answer small) inside it. Calls are serialized to stay
 * polite with the public instances; callers are expected to cache results.
 */
@Component
class OsmRegionSource(
  @Value("${mapgen.nominatim-url:https://nominatim.openstreetmap.org}") nominatimUrl: String,
  /** Comma-separated Overpass endpoints, tried in order (the main instance is sometimes unreachable from cloud hosts). */
  @Value("${mapgen.overpass-urls:https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter,https://overpass.private.coffee/api/interpreter}") overpassUrls: String,
  @Value("${mapgen.user-agent:TchuTchu-MapGenerator/1.0}") userAgent: String
) extends RegionSource:

  private val log = LoggerFactory.getLogger(classOf[OsmRegionSource])
  private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build()
  private val json = JsonMapper.builder().build()
  private val permit = new Semaphore(1, true)
  /** Regions wider than this (degrees) would make Overpass queries too heavy. */
  private val MaxSpanDegrees = 16.0

  override def load(region: String): RegionData =
    if !permit.tryAcquire(60, TimeUnit.SECONDS) then throw RegionSourceUnavailableException("Map generator is busy, try again in a minute")
    try
      val (name, bbox, outline) = resolve(region)
      val (places, peaks, lakes) = features(bbox)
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

  /** Returns the region name, its bounding box (south, west, north, east) and its outline. */
  private def resolve(region: String): (String, (Double, Double, Double, Double), List[List[LatLon]]) =
    val q = URLEncoder.encode(region, UTF_8)
    val url = s"$nominatimUrl/search?q=$q&format=jsonv2&limit=8&polygon_geojson=1&polygon_threshold=0.003&accept-language=en"
    val results = get(url, 20).values().asScala.toList
    val hit = results.find { r =>
      r.path("osm_type").asString("") == "relation" &&
        Set("Polygon", "MultiPolygon").contains(r.path("geojson").path("type").asString(""))
    }.getOrElse(throw RegionNotFoundException(s"No region boundary found for \"$region\""))
    val bbox = hit.path("boundingbox").values().asScala.map(_.asString("0").toDouble).toVector
    if bbox.size != 4 then throw RegionNotFoundException(s"No region boundary found for \"$region\"")
    if bbox(1) - bbox(0) > MaxSpanDegrees || bbox(3) - bbox(2) > MaxSpanDegrees then
      throw RegionNotFoundException(s"\"$region\" is too large; pick a country-sized region or smaller")
    val geo = hit.path("geojson")
    val polygons: List[JsonNode] =
      if geo.path("type").asString("") == "Polygon" then List(geo.path("coordinates"))
      else geo.path("coordinates").values().asScala.toList
    val outline = polygons.flatMap(_.values().asScala.headOption) // outer ring of each polygon
      .map(ring => ring.values().asScala.toList.map(c => LatLon(c.get(1).asDouble(), c.get(0).asDouble())))
    val name = hit.path("display_name").asString(region).split(",").map(_.trim).distinct.take(2).mkString(", ")
    (name, (bbox(0), bbox(2), bbox(1), bbox(3)), outline)

  /** Queries by bounding box, not by area: Overpass mirrors often lack area data, and the generator
   * already drops everything outside the region outline. */
  private def features(bbox: (Double, Double, Double, Double)): (List[GeoPlace], List[GeoPeak], List[GeoLake]) =
    val (s, w, n, e) = bbox
    val query =
      s"""[out:json][timeout:90][bbox:$s,$w,$n,$e];
         |node["place"~"^(city|town)$$"]["name"];
         |out body qt;
         |node["natural"="peak"]["ele"~"^(1[5-9][0-9]{2}|[2-9][0-9]{3})"];
         |out body qt;
         |(way["natural"="water"]["water"="lake"]["wikidata"];
         | relation["natural"="water"]["water"="lake"]["wikidata"];);
         |out geom qt;
         |""".stripMargin
    val body = "data=" + URLEncoder.encode(query, UTF_8)
    val endpoints = overpassUrls.split(",").map(_.trim).filter(_.nonEmpty).toList
    def attempt(urls: List[String], failures: List[String] = Nil): JsonNode = urls match
      case url :: rest =>
        val req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(120))
          .header("User-Agent", userAgent)
          .header("Accept", "application/json")
          .header("Content-Type", "application/x-www-form-urlencoded")
          .POST(HttpRequest.BodyPublishers.ofString(body)).build()
        try
          val answer = send(req)
          val remark = answer.path("remark").asString("")
          if answer.path("elements").isEmpty && remark.nonEmpty then
            throw RegionSourceUnavailableException(s"${req.uri().getHost} gave no data: ${OsmRegionSource.snippet(remark, 300)}")
          answer
        catch case e: RegionSourceUnavailableException =>
          log.warn("Overpass endpoint {} failed ({})", url, e.getMessage)
          val all = failures :+ e.getMessage
          if rest.nonEmpty then attempt(rest, all)
          else throw RegionSourceUnavailableException(s"All Overpass servers failed, try again later. ${all.mkString(" | ")}", e)
      case Nil => throw RegionSourceUnavailableException("No Overpass endpoint configured")
    OsmRegionSource.parseElements(attempt(endpoints).path("elements").values().asScala.toList)

object OsmRegionSource:

  /** A short single-line excerpt of a response body, for error messages. */
  def snippet(body: String, max: Int = 160): String =
    val flat = Option(body).getOrElse("").replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim
    if flat.isEmpty then "(empty body)" else if flat.length <= max then flat else flat.take(max) + "…"

  private def parsePopulation(tags: JsonNode, kind: String): Long =
    val raw = tags.path("population").asString("").replaceAll("[\\s,.'’]", "")
    raw.toLongOption.filter(_ > 0).getOrElse(if kind == "city" then 100000L else 10000L)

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
