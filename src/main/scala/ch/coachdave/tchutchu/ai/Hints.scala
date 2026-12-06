package ch.coachdave.tchutchu.ai

import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.game.UserAction.*

import scala.jdk.CollectionConverters.*

/**
 * Advice for a human player: what the sharp computer player would do in their seat, with a reason,
 * and the routes it would build for their open tickets.
 *
 * @param text  one sentence for the player
 * @param route index of the route to claim now, in the game's map, or -1
 * @param slot  face-up slot to take (0-4), -1 for the deck, or -2 when the advice is not about cards
 * @param plan  indices of the unclaimed routes on the way of the open tickets
 */
final case class Hint(text: String, route: Int = -1, slot: Int = Hint.NoSlot, plan: List[Int] = Nil):
  def toJson: String =
    val escaped = text.flatMap {
      case '"' => "\\\""
      case '\\' => "\\\\"
      case c if c < ' ' => " "
      case c => c.toString
    }
    s"""{"text":"$escaped","route":$route,"slot":$slot,"plan":${plan.mkString("[", ",", "]")}}"""

object Hint:
  val NoSlot: Int = -2

object Hints:

  def forPlayer(gs: GameState, playerId: PlayerId, map: GameMap): Hint =
    val brain = BotBrain(map, BotLevel.Sharp)
    val own = gs.playerState(playerId).get
    val v = brain.view(gs, playerId, own)
    val openTickets = own.tickets.toList.asScala.toList.filterNot(brain.isDone(_, v.ownRoutes))
    val plans = openTickets.flatMap(t => brain.planFor(t, v).map(t -> _))
    val plan = plans.flatMap(_._2).distinct.map(map.routes.indexOf).filter(_ >= 0)
    val blocked = openTickets.filterNot(t => plans.exists(_._1 == t))

    def because(r: Route): String = plans.collectFirst { case (t, routes) if routes.contains(r) => t } match
      case Some(t) => s"it is on your way for ${ticketName(t)}"
      case None if openTickets.isEmpty => "your tickets are done, so long routes are worth the most now"
      case None => "it scores now and frees your hand"

    if gs.isOver then Hint("The game is over.")
    else gs.getNextExpectedAction match
      case INITIAL_TICKETS_CHOSEN | ADDITIONAL_TICKETS_CHOSEN =>
        Hint("Keep tickets that share stations or lie along the same line; each one you do not finish costs its points.", plan = plan)
      case _ if gs.currentPlayerId != playerId => Hint("It is not your turn yet. The dotted routes are the way for your open tickets.", plan = plan)
      case ADDITIONAL_CARDS_CHOSEN => Hint("Pay the extra cards if this tunnel is on your way; give up if it would cost your last locomotives.", plan = plan)
      case DRAW_SECOND => cardHint(brain.decideSecondCard(v), v, plan, brain)
      case PLAY_TURN =>
        val blockedNote = blocked.headOption.map(t => s" ${ticketName(t)} is cut off; do not spend more on it.").getOrElse("")
        brain.decideTurn(v) match
          case brain.Move.Claim(r, _) =>
            Hint(s"Claim ${r.station1.name} – ${r.station2.name}: ${because(r)}.$blockedNote", route = map.routes.indexOf(r), plan = plan)
          case brain.Move.AskTickets => Hint("Your tickets are done and you have wagons left: draw new tickets.", plan = plan)
          case other => cardHint(other, v, plan, brain, blockedNote)
      case _ => Hint("Nothing to do right now.", plan = plan)

  private def cardHint(move: Any, v: BotBrain#View, plan: List[Int], brain: BotBrain, note: String = ""): Hint =
    val slot = move match
      case m: brain.Move.DrawCard @unchecked => m.slot
      case m: brain.Move.DrawSecond @unchecked => m.slot
      case _ => Constants.DECK_SLOT
    if slot == Constants.DECK_SLOT then Hint(s"Draw from the deck: no face-up card fits your plan.$note", slot = slot, plan = plan)
    else
      val card = v.faceUp(slot)
      val name = card.color.map(_.toString.toLowerCase).getOrElse("locomotive")
      val why = if card.color.isEmpty then "it pays for any route, and tunnels need them" else s"your planned routes still need $name"
      Hint(s"Take the face-up $name card: $why.$note", slot = slot, plan = plan)

  private def ticketName(t: Ticket): String =
    val from = t.trips.head.from.name
    if t.trips.size == 1 then s"$from → ${t.trips.head.to.name}" else s"$from → ${t.trips.map(_.to.name).distinct.sorted.mkString(" / ")}"
