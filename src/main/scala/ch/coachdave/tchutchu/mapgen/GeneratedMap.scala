package ch.coachdave.tchutchu.mapgen

/** Parameters that, together with the OpenStreetMap data of the region, fully determine a map. */
case class GenParams(region: String, cities: Int, seed: Long):
  require(region.trim.nonEmpty && region.length <= 100, "region must be 1 to 100 characters")
  require(cities >= GenParams.MinCities && cities <= GenParams.MaxCities, s"cities must be between ${GenParams.MinCities} and ${GenParams.MaxCities}")

object GenParams:
  val MinCities = 24
  val MaxCities = 50
  val DefaultCities = 36

case class MapStation(id: Int, name: String, x: Double, y: Double, population: Long, lat: Double, lon: Double)

/**
 * @param color one of the game's car colors (BLACK, VIOLET, BLUE, GREEN, YELLOW, ORANGE, RED, WHITE) or NEUTRAL
 * @param lane  0 for single routes; 1 and 2 for the two tracks of a double route
 */
case class MapRoute(id: String, from: Int, to: Int, length: Int, color: String, tunnel: Boolean, lane: Int)

case class MapTicket(from: Int, to: Int, points: Int)

case class MapPath(points: List[List[Double]], closed: Boolean)

case class MapLake(name: String, paths: List[MapPath])

case class MapPeak(name: String, x: Double, y: Double, elevation: Double)

case class MapStats(
  routeCount: Int,
  totalLength: Int,
  doubleRoutes: Int,
  tunnels: Int,
  lengthHistogram: Map[String, Int],
  lengthByColor: Map[String, Int],
  colorBalance: Double,
  minDegree: Int,
  maxDegree: Int,
  averageDegree: Double,
  ticketCount: Int,
  ticketPointsHistogram: Map[String, Int],
  connected: Boolean
)

case class GeneratedMap(
  id: String,
  title: String,
  region: String,
  cities: Int,
  seed: Long,
  width: Double,
  height: Double,
  outline: List[MapPath],
  lakes: List[MapLake],
  peaks: List[MapPeak],
  stations: List[MapStation],
  routes: List[MapRoute],
  tickets: List[MapTicket],
  stats: MapStats,
  attribution: String
)

object GeneratedMap:
  val Attribution = "Map data © OpenStreetMap contributors (ODbL)"
  val CarColors: List[String] = List("BLACK", "VIOLET", "BLUE", "GREEN", "YELLOW", "ORANGE", "RED", "WHITE")
  val Neutral = "NEUTRAL"
