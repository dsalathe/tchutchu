package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.gui.Info

/**
 * A computer player with someone looking over its shoulder: everything it is told about the game is also
 * passed to `viewer`, except the questions only the player answers (which tickets, which cards).
 * Used for "watch a match", where two computers play and the spectator sits behind player 1.
 */
class SpectatedBot(info: Info, map: GameMap, requestWake: () => Unit, level: BotLevel, initialViewer: Player)
  extends BotPlayer(info, map, requestWake, level):

  @volatile private var viewer: Player = initialViewer

  override def initPlayers(ownId: PlayerId, playerNames: Map[PlayerId, String]): Unit =
    super.initPlayers(ownId, playerNames)
    viewer.initPlayers(ownId, playerNames)

  override def receiveInfo(info: String): Unit =
    super.receiveInfo(info)
    viewer.receiveInfo(info)

  override def updateState(newState: PublicGameState, ownState: PlayerState): Unit =
    viewer.updateState(newState, ownState)
    super.updateState(newState, ownState)

  override def showSummary(json: String): Unit = viewer.showSummary(json)
  override def congratulate(winner: Option[PlayerId]): Unit = viewer.congratulate(winner)
  override def sendChatMessage(msg: String): Unit = viewer.sendChatMessage(msg)

  /** A spectator who reloads the page gets a new channel; the bot itself stays the same. */
  override def withNewChannel(channelId: String): Player =
    viewer = viewer.withNewChannel(channelId)
    this
