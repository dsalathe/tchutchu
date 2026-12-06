package ch.coachdave.tchutchu.game

import ch.coachdave.tchutchu.ai.BotLevel
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.sim.GameRunner
import org.mockito.ArgumentMatchers.{any, anyString}
import org.mockito.Mockito.{inOrder, mock, when}
import org.scalatest.funsuite.AnyFunSuite
import tools.jackson.databind.json.JsonMapper

import scala.jdk.CollectionConverters.*

class GameSummaryTest extends AnyFunSuite:

  private val finished = GameRunner.play(GameMap.swiss, BotLevel.Sharp, BotLevel.Sharp)

  test("the summary agrees with the engine's own scoring") {
    val summary = GameSummary.of(finished.finalState, GameMap.swiss)
    PlayerId.ALL.foreach { id =>
      val ps = finished.finalState.playerState(id).get
      val score = summary.players(id)
      assert(score.routePoints == ps.claimPoints)
      assert(score.ticketPoints == ps.ticketPoints)
      assert(score.tickets.size == ps.ticketCount)
      assert(score.total == ps.finalPoints + score.bonus)
    }
    assert(summary.players.values.exists(_.bonus == Constants.LONGEST_TRAIL_BONUS_POINTS))
  }

  test("the JSON carries totals, tickets and the longest trail as route indices") {
    val summary = GameSummary.of(finished.finalState, GameMap.swiss)
    val json = JsonMapper.builder().build().readTree(summary.toJson)
    assert(json.get("winner").asInt() == summary.winner.map(_.ordinal).getOrElse(-1))
    PlayerId.ALL.foreach { id =>
      val node = json.get("players").get(id.ordinal)
      val score = summary.players(id)
      assert(node.get("total").asInt() == score.total)
      assert(node.get("tickets").size() == score.tickets.size)
      val trail = node.get("trail").iterator().asScala.map(_.asInt()).toList
      assert(trail.map(GameMap.swiss.routes(_).length).sum == score.trail.length)
      assert(trail.forall(i => finished.finalState.playerState(id).get.routes.contains(GameMap.swiss.routes(i))))
    }
  }

  test("station names with quotes survive the JSON") {
    val a = Station(0, "Saint \"Quote\"")
    val b = Station(1, "Back\\slash")
    val score = PlayerScore(0, List(TicketScore(s"${a.name} → ${b.name}", -3)), Trail.longest(Nil), 0, 40)
    val json = JsonMapper.builder().build().readTree(GameSummary(PlayerId.ALL.map(_ -> score).toMap, GameMap.swiss).toJson)
    assert(json.get("players").get(0).get("tickets").get(0).get("label").asString() == "Saint \"Quote\" → Back\\slash")
  }

  test("both players get the scoreboard before the result") {
    val p1 = mock(classOf[Player])
    val p2 = mock(classOf[Player])
    when(p1.getInfo).thenReturn(new Info("A"))
    when(p2.getInfo).thenReturn(new Info("B"))
    val gs = finished.finalState.withUpdatedPlayers(Map(PlayerId.PLAYER_1 -> p1, PlayerId.PLAYER_2 -> p2))
    Game.endPhase(gs, GameMap.swiss)
    List(p1, p2).foreach { p =>
      val order = inOrder(p)
      order.verify(p).showSummary(anyString())
      order.verify(p).congratulate(any())
    }
  }
