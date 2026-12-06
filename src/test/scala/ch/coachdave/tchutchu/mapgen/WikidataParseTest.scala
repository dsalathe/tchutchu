package ch.coachdave.tchutchu.mapgen

import org.scalatest.funsuite.AnyFunSuite
import tools.jackson.databind.json.JsonMapper

import scala.jdk.CollectionConverters.*

class WikidataParseTest extends AnyFunSuite:
  private val json = JsonMapper.builder().build()
  private def bindings(s: String) = json.readTree(s).path("results").path("bindings").values().asScala.toList

  test("places are parsed, deduplicated by item and labelled") {
    val b = bindings("""{"results":{"bindings":[
      {"item":{"value":"http://www.wikidata.org/entity/Q72"},"itemLabel":{"value":"Zurich"},"loc":{"value":"Point(8.54 47.37)"},"pop":{"value":"421878"}},
      {"item":{"value":"http://www.wikidata.org/entity/Q72"},"itemLabel":{"value":"Zurich"},"loc":{"value":"Point(8.54 47.37)"},"pop":{"value":"402762"}},
      {"item":{"value":"http://www.wikidata.org/entity/Q68965"},"itemLabel":{"value":"Thun"},"loc":{"value":"Point(7.63 46.76)"},"pop":{"value":"43476"}},
      {"item":{"value":"http://www.wikidata.org/entity/Q999"},"itemLabel":{"value":"Q999"},"loc":{"value":"Point(7 46)"},"pop":{"value":"5000"}}
    ]}}""")
    val places = OsmRegionSource.parseWikidataPlaces(b)
    assert(places.map(_.name) == List("Zurich", "Thun"))
    assert(places.head.population == 421878 && places.head.kind == "city")
    assert(places.head.pos == LatLon(47.37, 8.54))
    assert(places(1).kind == "town")
  }

  test("peaks are parsed with their elevation") {
    val b = bindings("""{"results":{"bindings":[
      {"item":{"value":"http://www.wikidata.org/entity/Q1374"},"itemLabel":{"value":"Matterhorn"},"loc":{"value":"Point(7.6586 45.9764)"},"ele":{"value":"4478"}}
    ]}}""")
    assert(OsmRegionSource.parseWikidataPeaks(b) == List(GeoPeak("Matterhorn", LatLon(45.9764, 7.6586), 4478)))
  }

  test("queries put the box corners in lon lat order") {
    val q = OsmRegionSource.wikidataPlacesQuery(45.8, 5.9, 47.8, 10.5)
    assert(q.contains("Point(5.9 45.8)") && q.contains("Point(10.5 47.8)"))
    assert(q.contains("wd:Q1907114"), "metropolitan areas must be excluded")
  }
