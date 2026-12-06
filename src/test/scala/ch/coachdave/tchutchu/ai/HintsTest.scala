package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.game.UserAction.*
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.net.MapSerdes
import org.scalatest.funsuite.AnyFunSuite
import tools.jackson.databind.json.JsonMapper

import scala.jdk.CollectionConverters.*

/** Follows the hints for one seat through whole games: every hint must be a legal, sensible move. */
class HintsTest extends AnyFunSuite:

  private val map = GameMap.swiss
  private val serdes = MapSerdes(map)

  test("a player who follows every hint finishes the game with legal moves only") {
    val pending = scala.collection.mutable.LinkedHashSet[PlayerId]()
    val bots = PlayerId.ALL.map(id => id -> BotPlayer(new Info(id.toString), map, () => pending += id, BotLevel.Sharp)).toMap
    var gs = Game.joiningGame(Game.initGame(bots(PlayerId.PLAYER_1), PlayerId.PLAYER_1, SortedBag.of(map.tickets.asJava)), bots(PlayerId.PLAYER_2), PlayerId.PLAYER_2)
    val me = PlayerId.PLAYER_1
    var followed = 0
    var moves = 0
    while !gs.isOver && moves < 4000 && pending.nonEmpty do
      val id = pending.head
      pending -= id
      bots(id).woken()
      val hint = Hints.forPlayer(gs, me, map)
      assert(hint.text.nonEmpty)
      assert(hint.plan.forall(i => i >= 0 && i < map.routes.size))
      val own = gs.playerState(me).get
      assert(hint.plan.forall(i => !own.routes.contains(map.routes(i))), "the plan only lists routes still to build")
      val mine = id == me && gs.currentPlayerId == me
      val action: Option[(UserAction, String)] =
        if mine && gs.getNextExpectedAction == PLAY_TURN && hint.route >= 0 then
          val r = map.routes(hint.route)
          assert(own.canClaimRoute(r), s"hint suggests ${r.id} which cannot be claimed")
          followed += 1
          Some((PLAY_TURN, s"CLAIMING_ROUTE ${hint.route} ${ch.coachdave.tchutchu.net.Serdes.bagOfCard.serialize(own.possibleClaimCards(r).head)}"))
        else if mine && gs.getNextExpectedAction == PLAY_TURN && hint.slot != Hint.NoSlot then
          followed += 1
          Some((PLAY_TURN, s"FIRST_CARD ${hint.slot}"))
        else if mine && gs.getNextExpectedAction == DRAW_SECOND then
          assert(hint.slot != Hint.NoSlot)
          followed += 1
          Some((DRAW_SECOND, hint.slot.toString))
        else bots(id).nextAction(gs)
      action.foreach { case (a, d) =>
        moves += 1
        gs = Game.updateGame(gs, id, a, d, serdes)
      }
    assert(gs.isOver)
    assert(followed > 30, s"only $followed hints were followed")
    info(s"followed $followed hints; final points ${PlayerId.ALL.map(i => gs.playerState(i).get.finalPoints).mkString(" vs ")}")
  }

  test("the hint JSON is valid and escapes names") {
    val h = Hint("Claim \"A\" – B\\C", route = 3, slot = Hint.NoSlot, plan = List(1, 2))
    val json = JsonMapper.builder().build().readTree(h.toJson)
    assert(json.get("text").asString() == "Claim \"A\" – B\\C")
    assert(json.get("route").asInt() == 3 && json.get("plan").size() == 2)
  }
