package ch.coachdave.tchutchu.controller

import ch.coachdave.tchutchu.mapgen.{RegionData, RegionNotFoundException, RegionSource, Fixtures}
import org.junit.jupiter.api.Assertions.{assertEquals, assertTrue}
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.{Bean, Import, Primary}
import org.springframework.http.HttpStatus

@TestConfiguration
class FakeRegionSourceConfig:
  @Bean @Primary
  def fakeRegionSource: RegionSource = new RegionSource:
    def load(region: String): RegionData =
      if region.equalsIgnoreCase("switzerland") then Fixtures.switzerland
      else throw RegionNotFoundException(s"No region boundary found for \"$region\"")

@Import(Array(classOf[FakeRegionSourceConfig]))
class MapControllerTest extends BaseAppTest:

  @Test
  def generatesMapAndListsItInGallery(): Unit =
    val res = restTemplate.getForEntity(s"http://localhost:$port/api/maps/generate?region=Switzerland&cities=30&seed=5", classOf[String])
    assertEquals(HttpStatus.OK, res.getStatusCode)
    assertTrue(res.getBody.contains("\"stations\""))
    assertTrue(res.getBody.contains("OpenStreetMap"))
    val gallery = restTemplate.getForEntity(s"http://localhost:$port/api/maps/gallery", classOf[String])
    assertTrue(gallery.getBody.contains("switzerland-30-5"))
    val byId = restTemplate.getForEntity(s"http://localhost:$port/api/maps/switzerland-30-5", classOf[String])
    assertEquals(HttpStatus.OK, byId.getStatusCode)

  @Test
  def rejectsUnknownRegionAndBadParams(): Unit =
    val unknown = restTemplate.getForEntity(s"http://localhost:$port/api/maps/generate?region=Atlantis", classOf[String])
    assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, unknown.getStatusCode)
    assertTrue(unknown.getBody.contains("Atlantis"))
    val bad = restTemplate.getForEntity(s"http://localhost:$port/api/maps/generate?region=Switzerland&cities=500", classOf[String])
    assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, bad.getStatusCode)

  @Test
  def missingMapIs404(): Unit =
    assertEquals(HttpStatus.NOT_FOUND, restTemplate.getForEntity(s"http://localhost:$port/api/maps/nope", classOf[String]).getStatusCode)

  @Test
  def playtestsACuratedMap(): Unit =
    val gallery = restTemplate.getForEntity(s"http://localhost:$port/api/maps/gallery", classOf[String]).getBody
    val id = "\"id\":\"([^\"]+)\"".r.findFirstMatchIn(gallery).get.group(1)
    val res = restTemplate.getForEntity(s"http://localhost:$port/api/maps/$id/playtest", classOf[String])
    assertEquals(HttpStatus.OK, res.getStatusCode)
    assertTrue(res.getBody.contains("\"ticketsFinished\""))
    assertTrue(res.getBody.contains("\"routeUsage\""))
    assertEquals(HttpStatus.NOT_FOUND, restTemplate.getForEntity(s"http://localhost:$port/api/maps/nope/playtest", classOf[String]).getStatusCode)
