package ch.coachdave.tchutchu.sim

import ch.coachdave.tchutchu.ai.BotLevel
import ch.coachdave.tchutchu.game.{GameMap, PlayerId}
import ch.coachdave.tchutchu.mapgen.GeneratedMap
import com.google.common.cache.{Cache, CacheBuilder}
import org.springframework.stereotype.Service

import java.util.concurrent.TimeUnit

/**
 * What a few computer-versus-computer games say about a board.
 *
 * @param ticketsFinished  share of kept tickets that were finished
 * @param firstPlayerWins  share of decided games won by whoever moved first
 * @param routeUsage       route id -> share of games in which the route was claimed
 * @param ticketsDone      per ticket of the map, in order: share finished when kept, or -1 if nobody kept it
 */
case class Playtest(
  games: Int,
  level: String,
  ticketsFinished: Double,
  firstPlayerWins: Double,
  averageScore: Double,
  averageMargin: Double,
  averageTurns: Double,
  routeUsage: Map[String, Double],
  ticketsDone: List[Double]
)

/** Playtests boards on demand with the balance simulator and remembers the result per map. */
@Service
class PlaytestService:

  private val cache: Cache[String, Playtest] = CacheBuilder.newBuilder().maximumSize(300).expireAfterWrite(24, TimeUnit.HOURS).build()

  def playtest(map: GeneratedMap): Playtest = cache.get(map.id, () => PlaytestService.run(map, PlaytestService.Games))

object PlaytestService:
  val Games = 30
  private val Level = BotLevel.Expert

  def run(map: GeneratedMap, games: Int): Playtest =
    val gm = GameMap.from(map)
    val r = Simulate.run(map.id, gm, Level, Level, games)
    def round(d: Double) = math.round(d * 1000) / 1000.0
    val seats = PlayerId.ALL.toList
    val done = r.ticketStats.map { case (t, kept, share) => t -> (if kept == 0 then -1.0 else round(share)) }.toMap
    Playtest(
      games,
      Level.toString.toLowerCase,
      round(seats.map(r.ticketCompletion).sum / seats.size),
      round(r.firstPlayerWinRate),
      round(seats.map(r.avgTotal).sum / seats.size),
      round(r.avgMargin),
      round(r.avgTurns),
      r.routeUsage.map { case (route, share) => route.id -> round(share) }.toMap,
      gm.tickets.map(done.getOrElse(_, -1.0))
    )
