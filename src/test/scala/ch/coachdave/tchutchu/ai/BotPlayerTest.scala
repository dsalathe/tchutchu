package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.mapgen.{GenParams, MapService, RegionSourceUnavailableException}
import ch.coachdave.tchutchu.net.MapSerdes
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** Plays whole games between two bots, driving them the way the controller does. */
class BotPlayerTest extends AnyFunSuite:

  private case class Result(finalState: GameState, moves: Int, fallbacks: Int, maxHand: Int, avgHand: Double)

  private def playOut(map: GameMap, maxMoves: Int = 3000, level1: BotLevel = BotLevel.Sharp, level2: BotLevel = BotLevel.Sharp): Result =
    val pending = scala.collection.mutable.Set[PlayerId]()
    val b1 = BotPlayer(new Info("A"), map, () => pending += PlayerId.PLAYER_1, level1)
    val b2 = BotPlayer(new Info("B"), map, () => pending += PlayerId.PLAYER_2, level2)
    val bots = Map(PlayerId.PLAYER_1 -> b1, PlayerId.PLAYER_2 -> b2)
    var gs = Game.joiningGame(Game.initGame(b1, PlayerId.PLAYER_1, SortedBag.of(map.tickets.asJava)), b2, PlayerId.PLAYER_2)
    var moves = 0
    var fallbacks = 0
    var maxHand = 0
    var handSum = 0L
    var handN = 0
    while !gs.isOver && moves < maxMoves && pending.nonEmpty do
      val id = pending.head
      pending -= id
      val bot = bots(id)
      bot.woken()
      gs.playerState(id).foreach { ps => maxHand = maxHand max ps.cardCount; handSum += ps.cardCount; handN += 1 }
      bot.nextAction(gs).foreach { case (action, data) =>
        moves += 1
        gs =
          try Game.updateGame(gs, id, action, data, MapSerdes(map))
          catch case e: Exception =>
            fallbacks += 1
            val (a, d) = bot.fallbackAction(gs).getOrElse(fail(s"no fallback after ${e.getMessage}"))
            Game.updateGame(gs, id, a, d, MapSerdes(map))
      }
    Result(gs, moves, fallbacks, maxHand, handSum.toDouble / (handN max 1))

  private def check(name: String, map: GameMap): Unit =
    for seed <- 1 to sys.props.get("botGames").map(_.toInt).getOrElse(3) do
      val r = playOut(map)
      assert(r.finalState.isOver, s"$name game $seed did not finish after ${r.moves} moves")
      assert(r.fallbacks <= 2, s"$name game $seed needed ${r.fallbacks} fallback moves")
      PlayerId.ALL.foreach { id =>
        val ps = r.finalState.playerState(id).get
        assert(ps.routes.size >= 5, s"$name: $id claimed only ${ps.routes.size} routes")
        assert(ps.ticketCount >= 3)
      }
      val scores = PlayerId.ALL.map(id => r.finalState.playerState(id).get.finalPoints)
      info(f"$name game $seed: ${r.moves} moves, final points ${scores.mkString(" vs ")}, hand max ${r.maxHand} avg ${r.avgHand}%.1f")
      assert(r.maxHand <= 30, s"$name: a bot hoarded ${r.maxHand} cards")
      assert(scores.max > 20, s"$name: bots should score, got $scores")

  test("two bots finish a game on the classic Swiss board") {
    check("classic", GameMap.swiss)
  }

  test("two bots finish a game on a generated board") {
    val service = MapService(_ => throw RegionSourceUnavailableException("offline"))
    val m = service.curated.head
    check(m.id, GameMap.from(m))
  }

  test("a relaxed bot keeps the minimum of tickets and still finishes games") {
    for _ <- 1 to 10 do
      val r = playOut(GameMap.swiss, level1 = BotLevel.Sharp, level2 = BotLevel.Relaxed)
      assert(r.finalState.isOver)
      val relaxed = r.finalState.playerState(PlayerId.PLAYER_2).get
      assert(relaxed.ticketCount == 3, "relaxed never asks for more tickets")
      assert(relaxed.routes.size >= 5)
      val scores = PlayerId.ALL.map(id => r.finalState.playerState(id).get.finalPoints)
      info(s"sharp ${scores(0)} vs relaxed ${scores(1)}")
  }

  test("an expert bot finishes games and wins more often than not against a sharp one") {
    scala.util.Random.setSeed(7)
    val games = 60
    val results = (1 to games).map(_ => playOut(GameMap.swiss, level1 = BotLevel.Expert, level2 = BotLevel.Sharp))
    assert(results.forall(r => r.finalState.isOver && r.fallbacks <= 2))
    val diffs = results.map(r => r.finalState.playerState(PlayerId.PLAYER_1).get.finalPoints - r.finalState.playerState(PlayerId.PLAYER_2).get.finalPoints)
    info(f"expert minus sharp over $games games: ${diffs.sum.toDouble / games}%.1f points on average, ahead in ${diffs.count(_ > 0)} games")
    assert(diffs.sum > 0, "expert should outscore sharp on average")
  }
