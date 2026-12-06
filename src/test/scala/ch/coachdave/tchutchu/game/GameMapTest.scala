package ch.coachdave.tchutchu.game

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.mapgen.{Fixtures, GenParams, MapGenerator}
import ch.coachdave.tchutchu.net.MapSerdes
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

class GameMapTest extends AnyFlatSpec with Matchers:

  private val generated = MapGenerator.generate(Fixtures.switzerland, GenParams("Switzerland", 36, 3))
  private val gameMap = GameMap.from(generated)

  "GameMap.from" should "keep routes and tickets in the generated order" in {
    gameMap.routes.map(_.id) shouldBe generated.routes.map(_.id)
    gameMap.routes.map(_.length) shouldBe generated.routes.map(_.length)
    gameMap.routes.count(_.level == Route.Level.UNDERGROUND) shouldBe generated.stats.tunnels
    gameMap.routes.count(_.color.isEmpty) shouldBe generated.routes.count(_.color == "NEUTRAL")
    gameMap.tickets should have size generated.tickets.size
    gameMap.generated shouldBe Some(generated)
  }

  it should "have distinct ticket texts, as SortedBag ordering relies on them" in {
    gameMap.tickets.map(_.text).distinct should have size gameMap.tickets.size
  }

  "MapSerdes" should "encode routes and tickets as indices into the game's map" in {
    val serdes = MapSerdes(gameMap)
    val route = gameMap.routes(7)
    serdes.route.serialize(route) shouldBe "7"
    serdes.route.deserialize("7") shouldBe route
    val bag = SortedBag.of(gameMap.tickets.take(5).asJava)
    serdes.bagOfTicket.deserialize(serdes.bagOfTicket.serialize(bag)) shouldBe bag
  }

  "GameMap.swiss" should "match the classic Swiss board" in {
    GameMap.swiss.routes shouldBe ChMap.routes
    GameMap.swiss.generated shouldBe None
  }
