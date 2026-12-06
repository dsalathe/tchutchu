package ch.coachdave.tchutchu.sim

import ch.coachdave.tchutchu.SortedBag
import ch.coachdave.tchutchu.ai.{BotLevel, BotPlayer}
import ch.coachdave.tchutchu.game.*
import ch.coachdave.tchutchu.gui.Info
import ch.coachdave.tchutchu.net.MapSerdes

import scala.jdk.CollectionConverters.*

/** How one seat ended a simulated game. */
final case class Seat(
  level: BotLevel,
  routePoints: Int,
  ticketPoints: Int,
  bonus: Int,
  routes: List[Route],
  tickets: List[(Ticket, Boolean)],
  carsLeft: Int,
  cardsLeft: Int,
  longestTrail: Int
):
  def total: Int = routePoints + ticketPoints + bonus
  def ticketsKept: Int = tickets.size
  def ticketsDone: Int = tickets.count(_._2)

/** A finished (or abandoned) bot-versus-bot game. `turns` counts completed player turns, `moves` every message. */
final case class Outcome(
  seats: Map[PlayerId, Seat],
  firstPlayer: PlayerId,
  moves: Int,
  turns: Int,
  fallbacks: Int,
  finished: Boolean
):
  def winner: Option[PlayerId] =
    val a = seats(PlayerId.PLAYER_1).total
    val b = seats(PlayerId.PLAYER_2).total
    if a > b then Some(PlayerId.PLAYER_1) else if b > a then Some(PlayerId.PLAYER_2) else None

/**
 * Plays a whole game between two computer players, without Spring or a network: the bots are driven
 * through `Game.updateGame` exactly as the controller drives them. Used by the simulator CLI
 * ([[Simulate]]), by tests, and by anything that wants playtest numbers for a board.
 */
object GameRunner:

  def play(map: GameMap, level1: BotLevel, level2: BotLevel, maxMoves: Int = 4000): Outcome =
    val pending = scala.collection.mutable.LinkedHashSet[PlayerId]()
    val levels = Map(PlayerId.PLAYER_1 -> level1, PlayerId.PLAYER_2 -> level2)
    val bots = levels.map { case (id, level) => id -> BotPlayer(new Info(id.toString), map, () => pending += id, level) }
    val serdes = MapSerdes(map)
    var gs = Game.joiningGame(
      Game.initGame(bots(PlayerId.PLAYER_1), PlayerId.PLAYER_1, SortedBag.of(map.tickets.asJava)), bots(PlayerId.PLAYER_2), PlayerId.PLAYER_2)
    val first = gs.currentPlayerId
    var moves = 0
    var turns = 0
    var fallbacks = 0
    while !gs.isOver && moves < maxMoves && pending.nonEmpty do
      val id = pending.head
      pending -= id
      val bot = bots(id)
      bot.woken()
      bot.nextAction(gs).foreach { case (action, data) =>
        moves += 1
        val before = gs.currentPlayerId
        gs =
          try Game.updateGame(gs, id, action, data, serdes)
          catch case _: Exception =>
            fallbacks += 1
            bot.fallbackAction(gs) match
              case Some((a, d)) => Game.updateGame(gs, id, a, d, serdes)
              case None => gs
        if gs.currentPlayerId != before then turns += 1
      }
    Outcome(seats(gs, levels), first, moves, turns, fallbacks, gs.isOver)

  /** Final figures of both players, with the longest-trail bonus the end of the game hands out. */
  def seats(gs: GameState, levels: Map[PlayerId, BotLevel]): Map[PlayerId, Seat] =
    val trails = PlayerId.ALL.map(id => id -> Trail.longest(gs.playerState(id).get.routes).length).toMap
    val best = trails.values.max
    PlayerId.ALL.map { id =>
      val ps = gs.playerState(id).get
      val partition = partitionOf(ps.routes)
      val tickets = ps.tickets.toList.asScala.toList.map(t => t -> (t.points(partition) > 0))
      id -> Seat(levels(id), ps.claimPoints, ps.ticketPoints, if trails(id) == best then Constants.LONGEST_TRAIL_BONUS_POINTS else 0,
        ps.routes, tickets, ps.carCount, ps.cardCount, trails(id))
    }.toMap

  private def partitionOf(routes: List[Route]): StationPartition =
    val b = new StationPartition.Builder(routes.flatMap(r => List(r.station1.id, r.station2.id)).maxOption.getOrElse(0) + 1)
    routes.foreach(r => b.connect(r.station1, r.station2))
    b.build
