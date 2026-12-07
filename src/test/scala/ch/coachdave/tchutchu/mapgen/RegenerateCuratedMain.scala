package ch.coachdave.tchutchu.mapgen

import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.scala.DefaultScalaModule

import java.nio.file.{Files, Paths}

/**
 * Brings the curated boards in src/main/resources/maps up to the current balance rules, offline:
 * `make upgrade-maps`, then `make sim` to compare. (`MapGenerator.rebalance`: long routes take any color, chokepoints get a second track); stations, lengths, tunnels and tickets stay as curated.
 */
object RegenerateCuratedMain:
  def main(args: Array[String]): Unit =
    val mapper = JsonMapper.builder().addModule(DefaultScalaModule).build()
    val service = MapService(_ => throw RegionSourceUnavailableException("offline"))
    val only = args.toSet
    for m <- service.curated if only.isEmpty || only(m.id) do
      val out = MapGenerator.rebalance(m)
      Files.writeString(Paths.get(s"src/main/resources/maps/${m.id}.json"), mapper.writeValueAsString(out))
      println(f"${m.id}: ${m.routes.size} -> ${out.routes.size} routes, ${m.stats.totalLength} -> ${out.stats.totalLength} cars, double routes ${m.stats.doubleRoutes} -> ${out.stats.doubleRoutes}")
