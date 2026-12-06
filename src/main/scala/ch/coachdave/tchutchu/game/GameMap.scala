package ch.coachdave.tchutchu.game

import ch.coachdave.tchutchu.mapgen.GeneratedMap

/**
 * The board a game is played on: the hand-made Swiss map, or a generated one.
 * Route and ticket order matters: the wire protocol and the client refer to them by index.
 */
case class GameMap(id: String, stations: List[Station], routes: List[Route], tickets: List[Ticket], generated: Option[GeneratedMap])

object GameMap:

  val swiss: GameMap = GameMap("switzerland-classic", ChMap.stations, ChMap.routes, ChMap.tickets, None)

  def from(m: GeneratedMap): GameMap =
    val stations = m.stations.map(s => Station(s.id, s.name))
    val byId = stations.map(s => s.id -> s).toMap
    val routes = m.routes.map { r =>
      val color = if r.color == GeneratedMap.Neutral then None else Some(Color.valueOf(r.color))
      Route(r.id, byId(r.from), byId(r.to), r.length, if r.tunnel then Route.Level.UNDERGROUND else Route.Level.OVERGROUND, color)
    }
    val tickets = m.tickets.map(t => Ticket(byId(t.from), byId(t.to), t.points))
    GameMap(m.id, stations, routes, tickets, Some(m))
