package ch.coachdave.tchutchu.game

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.game.UserAction._
import Player.TurnKind.*
import Route.Level.*
import ch.coachdave.tchutchu.net.{MapSerdes, Serdes}
import ch.coachdave.tchutchu.net.Serdes.{bagOfCard, integer}

import scala.jdk.CollectionConverters.*
import scala.annotation.tailrec

object Game:
  
  def initGame(player: Player, playerId: PlayerId, tickets : SortedBag[Ticket]): GameState = GameState.initial(tickets, playerId, player)

  def joiningGame(gs: GameState, player: Player, playerId: PlayerId): GameState =
    val updatedGs : GameState = gs.withNewPlayer(playerId, player)
    if updatedGs.isGameFull then startGame(updatedGs) else updatedGs

  def updatePlayer(gs: GameState, channelId: String, playerId: PlayerId): GameState =
    val updatedGs = gs.withUpdatedPlayer(playerId, channelId)
    updatedGs.playerMap(playerId).updateState(updatedGs, updatedGs.playerState(playerId).get)
    updatedGs


  private def startGame(gs: GameState): GameState =
    val players = gs.playerMap
    // Send player info as "name|picture" pairs
    val playerInfoMap = players.map { case (pId, p) => 
      val info = p.getInfo
      pId -> s"${info.getPlayerName}|${info.getPlayerPicture}"
    }
    players.foreach{ case (pId, p) => p.initPlayers(pId, playerInfoMap) }
    broadcastInfo(players, players(gs.currentPlayerId).getInfo.willPlayFirst())
    val (distributed, initialTicketsDistributedState): (List[SortedBag[Ticket]], GameState) = gs.distributeTickets(players.size, Constants.INITIAL_TICKETS_COUNT)
    players.values.zip(distributed).foreach{ case (p, t) => p.setInitialTicketChoice(t)}
    players.values.foreach(p => {p.chooseInitialTickets})
    broadcastNewStates(players, initialTicketsDistributedState)
    initialTicketsDistributedState
  
  def updateGame(gs : GameState, currentPlayerId: PlayerId, action: UserAction, data: String, serdes: MapSerdes = Serdes.classic): GameState =
    import serdes.{bagOfTicket, route}
    require(action == gs.getNextExpectedAction, s"received action was $action but ${gs.getNextExpectedAction} was expected")
    require(currentPlayerId == gs.currentPlayerId || action == INITIAL_TICKETS_CHOSEN, s"with $action, received action from $currentPlayerId but expected ${gs.currentPlayerId}")
    require(!gs.isOver)

    val players = gs.playerMap
    val updatedGameState = action match
      case INITIAL_TICKETS_CHOSEN =>
        val updatedGs = gs.withInitiallyChosenTickets(currentPlayerId, bagOfTicket.deserialize(data))
        broadcastInfo(players, players(currentPlayerId).getInfo.keptTickets(updatedGs.playerState(currentPlayerId).get.ticketCount))
        if updatedGs.getNextExpectedAction == PLAY_TURN then broadcastInfo(players, players(updatedGs.currentPlayerId).getInfo.canPlay)
        updatedGs

      case PLAY_TURN =>
        val turnkind::remaining = data.split(" ").toList
        UserAction valueOf turnkind match
          case FIRST_CARD =>
            handleDrawCardAction(gs, nthCard = 1, integer.deserialize(remaining.head))

          case CLAIMING_ROUTE =>
            val claimedRoute::initialClaimCards::_: List[String] = remaining
            handleClaimRouteAction(gs, route.deserialize(claimedRoute), bagOfCard.deserialize(initialClaimCards))

          case ASK_MORE_TICKETS =>
            handleDrawTicketsAction(gs)

          case _ =>
            println(s"Not a valid turnkind: $turnkind")
            gs

      case DRAW_SECOND =>
        handleDrawCardAction(gs, 2, integer.deserialize(data))

      case ADDITIONAL_CARDS_CHOSEN =>
        val claimedRoute = gs.getClaimedRoute.get
        val initialClaimCards = gs.getInitialClaimCards.get
        val chosenAdditionalCards: SortedBag[Card] = bagOfCard.deserialize(data)
        if chosenAdditionalCards.isEmpty then
          broadcastInfo(players, gs.currentPlayer.getInfo.didNotClaimRoute(claimedRoute))
          gs.passTurn

        else
          val totalChosenCards = initialClaimCards.union(chosenAdditionalCards)
          broadcastInfo(gs.playerMap, gs.currentPlayer.getInfo.claimedRoute(claimedRoute, totalChosenCards))
          gs.withClaimedRoute(claimedRoute, totalChosenCards)

      case ADDITIONAL_TICKETS_CHOSEN =>
        val chosenTickets: SortedBag[Ticket] = bagOfTicket.deserialize(data)
        broadcastInfo(players, gs.currentPlayer.getInfo.keptTickets(chosenTickets.size))//TODO broadcast only when success no?
        gs.withChosenAdditionalTickets(chosenTickets)

      case _ =>
        println(s"invalid user action: $action")
        gs

    broadcastNewStates(players, updatedGameState)
    if updatedGameState.lastPlayer.exists(_.next == updatedGameState.currentPlayerId) then broadcastInfo(players,
      gs.currentPlayer.getInfo.lastTurnBegins(updatedGameState.playerState(gs.currentPlayerId).get.carCount))
    updatedGameState

  /** `playerId` gives up: the game ends now and the other player wins. Both get the usual result. */
  def forfeit(gs: GameState, playerId: PlayerId, map: GameMap = GameMap.swiss): GameState =
    val over = gs.withForfeit(playerId)
    endPhase(over, map)

  def endPhase(gs: GameState, map: GameMap = GameMap.swiss): GameState =
    val players: Map[PlayerId, Player] = gs.playerMap
    val summary = GameSummary.of(gs, map)
    summary.players.foreach { case (pId, score) =>
      if score.bonus > 0 && summary.forfeitedBy.isEmpty then broadcastInfo(players, players(pId).getInfo.getsLongestTrailBonus(score.trail))
    }
    broadcastNewStates(players, gs)
    val json = summary.toJson
    players.values.foreach(_.showSummary(json))
    // 2 players only. Need to readjust infos for more players
    val p1 = summary.players(PlayerId.PLAYER_1).total
    val p2 = summary.players(PlayerId.PLAYER_2).total
    (summary.forfeitedBy, summary.winner) match
      case (Some(quitter), Some(other)) =>
        broadcastInfo(players, Info.gaveUp(players(quitter).getInfo.getPlayerName, players(other).getInfo.getPlayerName))
      case (_, Some(PlayerId.PLAYER_1)) => broadcastInfo(players, players(PlayerId.PLAYER_1).getInfo.won(p1, p2))
      case (_, Some(PlayerId.PLAYER_2)) => broadcastInfo(players, players(PlayerId.PLAYER_2).getInfo.won(p2, p1))
      case _ => broadcastInfo(players, Info.draw(players.values.toList.map(_.getInfo.getPlayerName).asJava, p1))
    players.values.foreach(_.congratulate(summary.winner))
    gs

  private def handleDrawCardAction(gs: GameState, nthCard: Integer, slot: Integer): GameState =
    val players = gs.playerMap
    require(slot == Constants.DECK_SLOT || Constants.FACE_UP_CARD_SLOTS.contains(slot))
    val recreatedState: GameState = gs.withCardsDeckRecreatedIfNeeded
    require(recreatedState.cardState.deckSize >= 1)
    if slot == Constants.DECK_SLOT then
      val withDrawnState: GameState = recreatedState.withBlindlyDrawnCard(nthCard)
      broadcastInfo(players, gs.currentPlayer.getInfo.drewBlindCard)
      withDrawnState
    else
      val drawnFaceUp: Card = recreatedState.cardState.faceUpCards(slot)
      val withDrawnState: GameState = recreatedState.withDrawnFaceUpCard(slot, nthCard)
      broadcastInfo(players, gs.currentPlayer.getInfo.drewVisibleCard(drawnFaceUp))
      withDrawnState

  private def handleClaimRouteAction(gs: GameState, claimedRoute: Route, initialClaimCards: SortedBag[Card]): GameState =
    val players = gs.playerMap
    val player = gs.currentPlayer

    def claimRoute(state: GameState): GameState =
      val updatedGs: GameState = state.withClaimedRoute(claimedRoute, initialClaimCards)
      broadcastInfo(players, player.getInfo.claimedRoute(claimedRoute, initialClaimCards))
      updatedGs

    def handleTunnel(state: GameState, claimedRoute: Route): GameState =
      @tailrec
      def drawNCards(state: GameState, drawn: List[Card], remaining: Int): (SortedBag[Card], GameState) =
        if remaining == 0 then
          (SortedBag.of(drawn.asJava), state)
        else
          val recreatedState = state.withCardsDeckRecreatedIfNeeded
          drawNCards(recreatedState.withoutTopCard, recreatedState.topCard::drawn, remaining-1)

      broadcastInfo(players, gs.currentPlayer.getInfo.attemptsTunnelClaim(claimedRoute, initialClaimCards))
      val (drawnCards, drawnState) = drawNCards(state, Nil, Constants.ADDITIONAL_TUNNEL_CARDS)
      val backToDiscardState = drawnState.withMoreDiscardedCards(drawnCards)
      val additionalCardCount: Int = claimedRoute.additionalClaimCardsCount(initialClaimCards, drawnCards)

      broadcastInfo(players, player.getInfo.drewAdditionalCards(drawnCards, additionalCardCount))
      if additionalCardCount == 0 then
        claimRoute(backToDiscardState)

      else
        val options: List[SortedBag[Card]] = backToDiscardState.currentPlayerState.possibleAdditionalCards(additionalCardCount, initialClaimCards, drawnCards)
        if options.isEmpty then
          broadcastInfo(players, player.getInfo.didNotClaimRoute(claimedRoute))
          backToDiscardState.passTurn
        else
          player.chooseAdditionalCards(options)
          backToDiscardState.waitingForAdditionalCards(claimedRoute, initialClaimCards)

    claimedRoute.level match
      case UNDERGROUND => handleTunnel(gs, claimedRoute)
      case OVERGROUND => claimRoute(gs)

  private def handleDrawTicketsAction(gs: GameState): GameState =
    val players = gs.playerMap
    val player = gs.currentPlayer
    val drawnTickets: SortedBag[Ticket] = gs.topTickets(Constants.IN_GAME_TICKETS_COUNT)
    broadcastInfo(players, player.getInfo.drewTickets(Constants.IN_GAME_TICKETS_COUNT))
    player.chooseTickets(drawnTickets)
    gs.waitingForChosenTickets(drawnTickets)



  private def broadcastInfo(players: Map[PlayerId, Player], info: String): Unit = players.values.foreach(p => p.receiveInfo(info))
  private def broadcastNewStates(players: Map[PlayerId, Player], state: GameState): Unit = players.keys.foreach(pId => players.get(pId).map(p => p.updateState(state, state.playerState(pId).get)))
