package ch.coachdave.tchutchu.game

import ch.coachdave.tchutchu.ai.BotLevel
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.sim.GameRunner
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.{any, anyString}
import org.mockito.Mockito.{atLeastOnce, mock, verify, when}
import org.scalatest.funsuite.AnyFunSuite
import tools.jackson.databind.json.JsonMapper

import scala.jdk.CollectionConverters.*

class ForfeitTest extends AnyFunSuite:

  /** A game a few turns in, with mock players in both seats. */
  private def midGame(): (GameState, Player, Player) =
    val running = GameRunner.play(GameMap.swiss, BotLevel.Sharp, BotLevel.Sharp, maxMoves = 30).finalState
    assert(!running.isOver)
    val p1 = mock(classOf[Player])
    val p2 = mock(classOf[Player])
    when(p1.getInfo).thenReturn(new Info("Ada"))
    when(p2.getInfo).thenReturn(new Info("Bea"))
    (running.withUpdatedPlayers(Map(PlayerId.PLAYER_1 -> p1, PlayerId.PLAYER_2 -> p2)), p1, p2)

  test("giving up ends the game and the other player wins, whatever the score") {
    PlayerId.ALL.foreach { quitter =>
      val (gs, p1, p2) = midGame()
      val over = Game.forfeit(gs, quitter, GameMap.swiss)
      assert(over.isOver)
      assert(over.forfeitedBy.contains(quitter))
      assert(GameSummary.of(over, GameMap.swiss).winner.contains(quitter.next))
      List(p1, p2).foreach(p => verify(p).congratulate(Some(quitter.next)))
    }
  }

  test("both players hear who gave up, and the summary says so") {
    val (gs, p1, p2) = midGame()
    Game.forfeit(gs, PlayerId.PLAYER_1, GameMap.swiss)
    val infos = ArgumentCaptor.forClass(classOf[String])
    verify(p2, atLeastOnce()).receiveInfo(infos.capture())
    assert(infos.getAllValues.asScala.last.contains("Ada gave up. Bea wins"))
    val json = ArgumentCaptor.forClass(classOf[String])
    verify(p2).showSummary(json.capture())
    val node = JsonMapper.builder().build().readTree(json.getValue)
    assert(node.get("forfeit").asInt() == 0)
    assert(node.get("winner").asInt() == 1)
  }

  test("no move is accepted after giving up, and nobody can give up twice") {
    val (gs, _, _) = midGame()
    val over = Game.forfeit(gs, PlayerId.PLAYER_2, GameMap.swiss)
    assertThrows[IllegalArgumentException](over.withForfeit(PlayerId.PLAYER_1))
    assertThrows[IllegalArgumentException](Game.updateGame(over, over.currentPlayerId, over.getNextExpectedAction, ""))
  }

  test("a reconnect after giving up keeps the game over") {
    val (gs, _, _) = midGame()
    val over = Game.forfeit(gs, PlayerId.PLAYER_1, GameMap.swiss)
    assert(over.withUpdatedPlayers(over.playerMap).isOver)
  }

  test("a normal summary has no forfeit") {
    val finished = GameRunner.play(GameMap.swiss, BotLevel.Sharp, BotLevel.Sharp).finalState
    val node = JsonMapper.builder().build().readTree(GameSummary.of(finished, GameMap.swiss).toJson)
    assert(node.get("forfeit").asInt() == -1)
  }
