package ch.coachdave.tchutchu.sim

import ch.coachdave.tchutchu.ai.BotLevel
import ch.coachdave.tchutchu.game.{Constants, GameMap, PlayerId}
import org.scalatest.funsuite.AnyFunSuite

class SimulateTest extends AnyFunSuite:

  test("a simulated game ends with consistent figures for both seats") {
    val o = GameRunner.play(GameMap.swiss, BotLevel.Sharp, BotLevel.Relaxed)
    assert(o.finished)
    assert(o.turns > 20 && o.moves >= o.turns)
    PlayerId.ALL.foreach { id =>
      val s = o.seats(id)
      assert(s.carsLeft == Constants.INITIAL_CAR_COUNT - s.routes.map(_.length).sum)
      assert(s.total == s.routePoints + s.ticketPoints + s.bonus)
      assert(s.ticketsDone <= s.ticketsKept && s.ticketsKept >= 3)
    }
    assert(o.seats.values.exists(_.bonus == Constants.LONGEST_TRAIL_BONUS_POINTS), "someone gets the longest-trail bonus")
  }

  test("the report covers every board and adds up") {
    val boards = Simulate.boards("all")
    assert(boards.map(_._1).contains("classic") && boards.size >= 2)
    val (name, map) = boards.last
    val r = Simulate.run(name, map, BotLevel.Sharp, BotLevel.Sharp, 4)
    assert(r.games == 4 && r.unfinished == 0)
    assert(math.abs(r.winRate(PlayerId.PLAYER_1) + r.winRate(PlayerId.PLAYER_2) + r.drawRate - 1.0) < 1e-9)
    assert(r.routeUsage.size == map.routes.size)
    assert(r.fairness >= 0 && r.fairness <= 100)
    val text = Simulate.table(List(r)) + Simulate.routes(r) + Simulate.tickets(r) + Simulate.csv(List(r))
    assert(text.contains(name))
  }

  test("an unknown board is refused with the list of known ones") {
    val e = intercept[RuntimeException](Simulate.boards("atlantis"))
    assert(e.getMessage.contains("classic"))
  }
