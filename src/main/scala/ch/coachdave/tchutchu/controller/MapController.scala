package ch.coachdave.tchutchu.controller

import ch.coachdave.tchutchu.mapgen.*
import org.springframework.http.{CacheControl, HttpStatus, ResponseEntity}
import org.springframework.web.bind.annotation.*

import java.util.concurrent.TimeUnit

@RestController
@RequestMapping(path = Array("/api/maps"))
class MapController(service: MapService, playtests: ch.coachdave.tchutchu.sim.PlaytestService):

  private val log = org.slf4j.LoggerFactory.getLogger(classOf[MapController])

  @GetMapping(path = Array("/gallery"))
  def gallery(): ResponseEntity[List[GalleryEntry]] =
    ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.MINUTES)).body(service.gallery)

  @GetMapping(path = Array("/generate"))
  def generate(
    @RequestParam("region") region: String,
    @RequestParam(name = "cities", defaultValue = "36") cities: Int,
    @RequestParam(name = "seed", defaultValue = "1") seed: Long
  ): ResponseEntity[GeneratedMap] =
    val map = service.generate(GenParams(region, cities, seed))
    ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic()).body(map)

  @GetMapping(path = Array("/{id}"))
  def byId(@PathVariable("id") id: String): ResponseEntity[GeneratedMap] =
    service.byId(id).map(ResponseEntity.ok(_)).getOrElse(ResponseEntity.notFound().build())

  /** Playtest numbers for a map this instance knows (curated, or generated recently). Slow the first time (~2 s), then cached. */
  @GetMapping(path = Array("/{id}/playtest"))
  def playtest(@PathVariable("id") id: String): ResponseEntity[ch.coachdave.tchutchu.sim.Playtest] =
    service.byId(id).map(m => ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS)).body(playtests.playtest(m)))
      .getOrElse(ResponseEntity.notFound().build())

  @ExceptionHandler(Array(classOf[IllegalArgumentException], classOf[RegionNotFoundException], classOf[MapGenerator.GenerationException]))
  def badRequest(e: RuntimeException): ResponseEntity[Map[String, String]] =
    ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(Map("error" -> e.getMessage))

  @ExceptionHandler(Array(classOf[RuntimeException]))
  def unexpected(e: RuntimeException): ResponseEntity[Map[String, String]] =
    log.error("Map generation failed", e)
    ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map("error" -> s"Map generation failed (${e.getClass.getSimpleName}: ${e.getMessage})"))

  @ExceptionHandler(Array(classOf[RegionSourceUnavailableException]))
  def unavailable(e: RuntimeException): ResponseEntity[Map[String, String]] =
    ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map("error" -> e.getMessage))
