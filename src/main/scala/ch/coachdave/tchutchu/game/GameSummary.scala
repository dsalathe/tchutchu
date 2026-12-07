package ch.coachdave.tchutchu.game

import scala.jdk.CollectionConverters.*

/** What one ticket was worth at the end: the best connected destination, or minus the cheapest one. */
final case class TicketScore(label: String, points: Int):
  def done: Boolean = points > 0

/** The final figures of one player. `trail` is their longest trail; `bonus` is non-zero if it is the longest of the game. */
final case class PlayerScore(routePoints: Int, tickets: List[TicketScore], trail: Trail, bonus: Int, carsLeft: Int):
  def ticketPoints: Int = tickets.map(_.points).sum
  def total: Int = routePoints + ticketPoints + bonus

/** The scoreboard shown to both players when the game ends. Tickets become public at that point. */
final case class GameSummary(players: Map[PlayerId, PlayerScore], map: GameMap, forfeitedBy: Option[PlayerId] = None):

  /** The other player when somebody gave up, otherwise the higher total. */
  def winner: Option[PlayerId] = forfeitedBy.map(_.next).orElse(byScore)

  private def byScore: Option[PlayerId] =
    val a = players(PlayerId.PLAYER_1).total
    val b = players(PlayerId.PLAYER_2).total
    if a > b then Some(PlayerId.PLAYER_1) else if b > a then Some(PlayerId.PLAYER_2) else None

  /** Compact JSON for the client; routes are indices into the game's map, like everywhere on the wire. */
  def toJson: String =
    def str(s: String) = "\"" + s.flatMap {
      case '"' => "\\\""
      case '\\' => "\\\\"
      case c if c < ' ' => " "
      case c => c.toString
    } + "\""
    def player(p: PlayerScore) =
      val tickets = p.tickets.map(t => s"""{"label":${str(t.label)},"points":${t.points}}""").mkString("[", ",", "]")
      val trail = p.trail.routes.map(map.routes.indexOf).filter(_ >= 0).mkString("[", ",", "]")
      s"""{"routePoints":${p.routePoints},"ticketPoints":${p.ticketPoints},"bonus":${p.bonus},"total":${p.total},"carsLeft":${p.carsLeft},"trailLength":${p.trail.length},"trail":$trail,"tickets":$tickets}"""
    val w = winner.map(_.ordinal).getOrElse(-1)
    val f = forfeitedBy.map(_.ordinal).getOrElse(-1)
    s"""{"winner":$w,"forfeit":$f,"players":[${PlayerId.ALL.map(id => player(players(id))).mkString(",")}]}"""

object GameSummary:

  def of(gs: GameState, map: GameMap): GameSummary =
    val trails = PlayerId.ALL.map(id => id -> Trail.longest(gs.playerState(id).get.routes)).toMap
    val longest = trails.values.map(_.length).max
    GameSummary(PlayerId.ALL.map { id =>
      val ps = gs.playerState(id).get
      val partition = partitionOf(ps.routes)
      val tickets = ps.tickets.toList.asScala.toList.map(t => ticketScore(t, partition)).sortBy(-_.points)
      id -> PlayerScore(ps.claimPoints, tickets, trails(id), if trails(id).length == longest then Constants.LONGEST_TRAIL_BONUS_POINTS else 0, ps.carCount)
    }.toMap, map, gs.forfeitedBy)

  private def ticketScore(t: Ticket, partition: StationPartition): TicketScore =
    val reached = t.trips.filter(trip => partition.connected(trip.from, trip.to))
    val from = t.trips.head.from.name
    if reached.nonEmpty then
      val best = reached.maxBy(_.points)
      TicketScore(s"$from → ${best.to.name}", best.points)
    else
      val cheapest = t.trips.minBy(_.points)
      val to = if t.trips.size == 1 then cheapest.to.name else t.trips.map(_.to.name).distinct.sorted.mkString(" / ")
      TicketScore(s"$from → $to", -cheapest.points)

  def partitionOf(routes: List[Route]): StationPartition =
    val b = new StationPartition.Builder(routes.flatMap(r => List(r.station1.id, r.station2.id)).maxOption.getOrElse(0) + 1)
    routes.foreach(r => b.connect(r.station1, r.station2))
    b.build
