package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.game.UserAction.*
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.net.{MapSerdes, Serdes}

import java.util.concurrent.atomic.AtomicBoolean
import scala.jdk.CollectionConverters.*

/**
 * A computer opponent. The game talks to it like to any player; whenever something changes it asks to be woken up
 * (`requestWake`), and on wake-up the controller calls [[nextAction]] with the current state and applies the result
 * through the same path as a human's message.
 */
class BotPlayer(val info: Info, map: GameMap, requestWake: () => Unit, level: BotLevel = BotLevel.Sharp) extends Player:

  private val brain = BotBrain(map, level)
  private val serdes = MapSerdes(map)
  private val wakePending = AtomicBoolean(false)

  @volatile private var ownId: PlayerId = PlayerId.PLAYER_2
  @volatile private var initialOptions: Option[SortedBag[Ticket]] = None
  @volatile private var ticketOptions: Option[SortedBag[Ticket]] = None
  @volatile private var additionalOptions: Option[List[SortedBag[Card]]] = None
  @volatile private var lastClaim: Option[Route] = None

  private def wake(): Unit = if wakePending.compareAndSet(false, true) then requestWake()

  /** Called by the controller when the wake-up fires, before deciding. */
  def woken(): Unit = wakePending.set(false)

  /** The message this bot sends now, as (action, data) for Game.updateGame, or None if it is not its move. */
  def nextAction(gs: GameState): Option[(UserAction, String)] =
    if gs.isOver then return None
    val own = gs.playerState(ownId).get
    val v = brain.view(gs, ownId, own)
    import serdes.{bagOfTicket, route}
    gs.getNextExpectedAction match
      case INITIAL_TICKETS_CHOSEN if own.tickets.isEmpty =>
        initialOptions.map { options =>
          initialOptions = None
          val kept = brain.chooseTickets(options.toList.asScala.toList, Constants.INITIAL_TICKETS_COUNT - 2, v)
          (INITIAL_TICKETS_CHOSEN, bagOfTicket.serialize(kept))
        }
      case _ if gs.currentPlayerId != ownId => None
      case PLAY_TURN =>
        Some(brain.decideTurn(v) match
          case brain.Move.Claim(r, cards) =>
            lastClaim = Some(r)
            (PLAY_TURN, s"CLAIMING_ROUTE ${route.serialize(r)} ${Serdes.bagOfCard.serialize(cards)}")
          case brain.Move.AskTickets => (PLAY_TURN, "ASK_MORE_TICKETS")
          case brain.Move.DrawCard(slot) => (PLAY_TURN, s"FIRST_CARD $slot")
          case other => throw IllegalStateException(s"unexpected move $other"))
      case DRAW_SECOND =>
        brain.decideSecondCard(v) match
          case brain.Move.DrawSecond(slot) => Some((DRAW_SECOND, slot.toString))
          case _ => None
      case ADDITIONAL_TICKETS_CHOSEN =>
        ticketOptions.map { options =>
          ticketOptions = None
          (ADDITIONAL_TICKETS_CHOSEN, bagOfTicket.serialize(brain.chooseTickets(options.toList.asScala.toList, 1, v)))
        }
      case ADDITIONAL_CARDS_CHOSEN =>
        additionalOptions.map { options =>
          additionalOptions = None
          brain.decideAdditional(options, lastClaim, v) match
            case brain.Move.AdditionalCards(cards) => (ADDITIONAL_CARDS_CHOSEN, Serdes.bagOfCard.serialize(cards))
            case _ => (ADDITIONAL_CARDS_CHOSEN, "")
        }
      case _ => None

  /** A move that is always legal on its turn, used if a planned move was rejected. */
  def fallbackAction(gs: GameState): Option[(UserAction, String)] =
    if gs.isOver || gs.currentPlayerId != ownId then None
    else gs.getNextExpectedAction match
      case PLAY_TURN if gs.cardState.deckSize + gs.cardState.discardsSize >= 2 => Some((PLAY_TURN, s"FIRST_CARD ${Constants.DECK_SLOT}"))
      case PLAY_TURN => Some((PLAY_TURN, "FIRST_CARD 0"))
      case DRAW_SECOND => Some((DRAW_SECOND, if gs.cardState.deckSize + gs.cardState.discardsSize >= 1 then Constants.DECK_SLOT.toString else "0"))
      case ADDITIONAL_CARDS_CHOSEN => Some((ADDITIONAL_CARDS_CHOSEN, ""))
      case _ => None

  // ---------- Player ----------

  override def initPlayers(ownId: PlayerId, playerNames: Map[PlayerId, String]): Unit = this.ownId = ownId
  override def receiveInfo(info: String): Unit = ()
  override def updateState(newState: PublicGameState, ownState: PlayerState): Unit = wake()
  override def setInitialTicketChoice(tickets: SortedBag[Ticket]): Unit = initialOptions = Some(tickets)
  override def chooseInitialTickets: Unit = wake()
  override def nextTurn: Unit = wake()
  override def chooseTickets(options: SortedBag[Ticket]): Unit = { ticketOptions = Some(options); wake() }
  override def drawSlot: Unit = ()
  override def claimedRoute: Unit = ()
  override def initialClaimCards: Unit = ()
  override def chooseAdditionalCards(options: List[SortedBag[Card]]): Unit = { additionalOptions = Some(options); wake() }
  override def getInfo: Info = info
  override def getUserName: String = info.getPlayerName
  override def sendChatMessage(msg: String): Unit = ()
  override def congratulate(winner: Option[PlayerId]): Unit = ()
  override def withNewChannel(channelId: String): Player = this

object BotPlayer:
  val Names: Vector[String] = Vector("Bot Bernina", "Bot Gotthard", "Bot Albula", "Bot Lötschberg", "Bot Furka", "Bot Simplon")
