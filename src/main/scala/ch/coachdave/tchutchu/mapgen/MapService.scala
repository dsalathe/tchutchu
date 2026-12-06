package ch.coachdave.tchutchu.mapgen

import com.google.common.cache.{Cache, CacheBuilder}
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.scala.DefaultScalaModule

import java.util.concurrent.TimeUnit
import scala.jdk.CollectionConverters.*

case class GalleryEntry(id: String, title: String, region: String, cities: Int, seed: Long, routes: Int, tickets: Int, curated: Boolean)

/**
 * Generates maps (caching region data and results) and serves the public gallery:
 * curated maps shipped in `resources/maps/`, plus maps recently generated on this instance.
 */
@Service
class MapService(source: RegionSource):

  private val log = LoggerFactory.getLogger(classOf[MapService])
  private val mapper = JsonMapper.builder().addModule(DefaultScalaModule).build()

  private val regionCache: Cache[String, RegionData] =
    CacheBuilder.newBuilder().maximumSize(40).expireAfterWrite(12, TimeUnit.HOURS).build()
  private val mapCache: Cache[String, GeneratedMap] =
    CacheBuilder.newBuilder().maximumSize(200).expireAfterAccess(24, TimeUnit.HOURS).build()
  private val recent = new java.util.concurrent.ConcurrentLinkedDeque[GalleryEntry]()
  private val RecentLimit = 24

  val curated: List[GeneratedMap] = loadCurated()

  def generate(params: GenParams): GeneratedMap =
    val id = MapGenerator.mapId(params)
    curated.find(_.id == id).orElse(Option(mapCache.getIfPresent(id))).getOrElse {
      val key = params.region.trim.toLowerCase
      val data =
        try regionCache.get(key, () => source.load(params.region.trim))
        catch case e: com.google.common.util.concurrent.UncheckedExecutionException if e.getCause != null => throw e.getCause
      val map = MapGenerator.generate(data, params)
      mapCache.put(id, map)
      remember(entry(map, curated = false))
      map
    }

  def byId(id: String): Option[GeneratedMap] = curated.find(_.id == id).orElse(Option(mapCache.getIfPresent(id)))

  def gallery: List[GalleryEntry] =
    val cur = curated.map(entry(_, curated = true))
    cur ++ recent.asScala.toList.filterNot(r => cur.exists(_.id == r.id))

  private def remember(e: GalleryEntry): Unit =
    recent.removeIf(_.id == e.id)
    recent.addFirst(e)
    while recent.size > RecentLimit do recent.pollLast()

  private def entry(m: GeneratedMap, curated: Boolean) =
    GalleryEntry(m.id, m.title, m.region, m.cities, m.seed, m.routes.size, m.tickets.size, curated)

  private def loadCurated(): List[GeneratedMap] =
    val cl = getClass.getClassLoader
    Option(cl.getResourceAsStream("maps/index.txt")).toList.flatMap { in =>
      try scala.io.Source.fromInputStream(in, "UTF-8").getLines().map(_.trim).filter(l => l.nonEmpty && !l.startsWith("#")).toList
      finally in.close()
    }.flatMap { file =>
      Option(cl.getResourceAsStream(s"maps/$file")) match
        case Some(in) =>
          try Some(mapper.readValue(in, classOf[GeneratedMap]))
          catch case e: Exception =>
            log.warn("Skipping curated map {}: {}", file, e.getMessage)
            None
          finally in.close()
        case None =>
          log.warn("Curated map {} listed but missing", file)
          None
    }
