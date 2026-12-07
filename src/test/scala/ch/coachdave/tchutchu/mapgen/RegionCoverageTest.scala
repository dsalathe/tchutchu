package ch.coachdave.tchutchu.mapgen

import com.sun.net.httpserver.HttpServer
import org.scalatest.funsuite.AnyFunSuite

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.atomic.AtomicInteger

class RegionCoverageTest extends AnyFunSuite:
  import OsmRegionSource.*

  private def square(lat: Double, lon: Double, size: Double) =
    List(LatLon(lat, lon), LatLon(lat, lon + size), LatLon(lat + size, lon + size), LatLon(lat + size, lon), LatLon(lat, lon))

  test("far-off small islands are dropped, near islands and big parts kept") {
    val mainland = square(35.5, 139.0, 1.0)
    val near = square(34.7, 139.3, 0.1)      // like Izu Oshima
    val far = square(27.0, 142.0, 0.1)       // like the Ogasawara islands
    val big = square(10.0, 100.0, 0.8)       // a second large part stays wherever it is
    val kept = dropOutlyingIslands(List(mainland, near, far, big))
    assert(kept.contains(mainland) && kept.contains(near) && kept.contains(big))
    assert(!kept.contains(far))
    val (s, w, n, e) = bboxOf(dropOutlyingIslands(List(mainland, near, far)))
    assert(n - s < 2 && e - w < 2)
  }

  test("region scale: cantons normal, big countries large, continents refused") {
    assert(scaleOf((46.2, 6.0, 46.99, 7.25)) == Scale.Normal)   // Vaud
    assert(scaleOf((8.4, 102.1, 23.4, 109.5)) == Scale.Normal)  // Vietnam
    assert(scaleOf((24.5, -125.0, 49.4, -66.9)) == Scale.Large) // contiguous United States
    assert(scaleOf((41.0, 19.0, 82.0, 180.0)) == Scale.TooLarge) // Russia
  }

  test("small regions add villages then suburbs; large regions only towns") {
    assert(fillTiers((46.2, 6.0, 46.99, 7.25), Scale.Normal) == List("village", "suburb|quarter|neighbourhood|hamlet"))
    assert(fillTiers((8.4, 102.1, 23.4, 109.5), Scale.Normal).isEmpty)
    assert(fillTiers((24.5, -125.0, 49.4, -66.9), Scale.Large) == List("town"))
    assert(overpassQuery((24.5, -125.0, 49.4, -66.9), Scale.Large).contains("^(city)$"))
    assert(!overpassQuery((24.5, -125.0, 49.4, -66.9), Scale.Large).contains("lake"))
  }

  test("tiles cover the box without gaps") {
    val b = (8.4, 102.1, 23.4, 109.5)
    val ts = tiles(b)
    assert(ts.size == 8)
    assert(ts.map(_._1).min == 8.4 && ts.map(_._3).max == 23.4 && ts.map(_._2).min == 102.1 && math.abs(ts.map(_._4).max - 109.5) < 1e-9)
    assert(ts.forall((s, w, n, e) => n - s <= 4.0 + 1e-9 && e - w <= 4.0 + 1e-9))
  }

  test("places without a population tag rank by kind") {
    val json = tools.jackson.databind.json.JsonMapper.builder().build()
    def node(kind: String) = json.readTree(s"""{"type":"node","id":1,"lat":1,"lon":1,"tags":{"place":"$kind","name":"x"}}""")
    val pops = List("city", "town", "village", "hamlet").map(k => parseElements(List(node(k)))._1.head.population)
    assert(pops == pops.sorted.reverse && pops.distinct.size == 4)
  }

  /** A fake Nominatim + Overpass + Wikidata on localhost. */
  private def withServer(overpass: String => Option[String], wikidata: Option[String] = None)(f: (OsmRegionSource, AtomicInteger) => Unit): Unit =
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    val overpassCalls = AtomicInteger()
    def reply(ex: com.sun.net.httpserver.HttpExchange, code: Int, body: String) =
      val bytes = body.getBytes(UTF_8)
      ex.sendResponseHeaders(code, bytes.length)
      ex.getResponseBody.write(bytes)
      ex.close()
    server.createContext("/search", ex => reply(ex, 200,
      """[{"osm_type":"relation","display_name":"Vaud, Switzerland","boundingbox":["46.0","47.0","6.0","7.0"],
        |"geojson":{"type":"Polygon","coordinates":[[[6.0,46.0],[7.0,46.0],[7.0,47.0],[6.0,47.0],[6.0,46.0]]]}}]""".stripMargin))
    server.createContext("/overpass", ex =>
      overpassCalls.incrementAndGet()
      val query = java.net.URLDecoder.decode(new String(ex.getRequestBody.readAllBytes(), UTF_8), UTF_8)
      overpass(query) match
        case Some(body) => reply(ex, 200, body)
        case None => reply(ex, 504, "Gateway timeout"))
    server.createContext("/wikidata", ex => wikidata match
      case Some(body) => reply(ex, 200, body)
      case None => reply(ex, 503, "down"))
    server.start()
    try
      val base = s"http://127.0.0.1:${server.getAddress.getPort}"
      f(OsmRegionSource(base, s"$base/overpass", s"$base/wikidata", "test"), overpassCalls)
    finally server.stop(0)

  private def nodes(kind: String, count: Int, idBase: Int) =
    (0 until count).map(i => s"""{"type":"node","id":${idBase + i},"lat":${46.05 + (i % 9) * 0.1},"lon":${6.05 + (i / 9) * 0.1},"tags":{"place":"$kind","name":"$kind$i"}}""").mkString(",")

  test("a region with few towns is filled with villages") {
    withServer(q =>
      if q.contains("city|town") then Some(s"""{"elements":[${nodes("town", 21, 0)}]}""")
      else if q.contains("village") then Some(s"""{"elements":[${nodes("village", 60, 1000)}]}""")
      else Some("""{"elements":[]}""")
    ) { (source, _) =>
      val data = source.load("Vaud")
      assert(data.places.count(_.kind == "town") == 21)
      assert(data.places.count(_.kind == "village") == 60)
      assert(data.places.size >= FillTarget)
    }
  }

  test("when every source fails the error is short and friendly") {
    withServer(_ => None) { (source, calls) =>
      val e = intercept[RegionSourceUnavailableException](source.load("Vaud"))
      assert(e.getMessage.startsWith("The map data services (OpenStreetMap and Wikidata) are not answering for Vaud, Switzerland"))
      assert(!e.getMessage.contains("504"))
      assert(calls.get() == 2) // the only server, tried twice
    }
  }

  test("Wikidata fills in when Overpass is down") {
    val rows = (0 until 30).map(i =>
      s"""{"item":{"value":"http://www.wikidata.org/entity/Q${i + 1}"},"itemLabel":{"value":"Town$i"},
         |"loc":{"value":"Point(${6.05 + (i / 9) * 0.1} ${46.05 + (i % 9) * 0.1})"},"pop":{"value":"${5000 + i}"}}""".stripMargin).mkString(",")
    withServer(_ => None, Some(s"""{"results":{"bindings":[$rows]}}""")) { (source, _) =>
      val data = source.load("Vaud")
      assert(data.places.size == 30 && data.lakes.isEmpty)
    }
  }

  test("islands of a boundary that runs out to sea are dropped once clipped to land") {
    // A Tokyo-like boundary: mainland plus a box of sea holding a chain of islands far to the south.
    val mainland = square(35.5, 139.0, 0.5)
    val chain = (0 until 5).map(i => square(34.6 - i * 0.35, 139.3, 0.05)).toList
    val kept = dropOutlyingIslands(mainland :: chain, MapGenerator.IslandMargin)
    assert(kept == List(mainland))
  }
